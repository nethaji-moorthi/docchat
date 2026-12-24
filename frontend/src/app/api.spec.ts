import { TestBed } from '@angular/core/testing';

import { AnswerEvent, Api } from './api';

describe('Api', () => {
  const respond = vi.fn<typeof fetch>();
  let api: Api;

  beforeEach(() => {
    localStorage.clear();
    respond.mockReset();
    vi.stubGlobal('fetch', respond);
    api = TestBed.inject(Api);
  });

  afterEach(() => vi.unstubAllGlobals());

  async function ask(): Promise<AnswerEvent[]> {
    const events: AnswerEvent[] = [];
    for await (const event of api.ask('Hi', [], new AbortController().signal)) {
      events.push(event);
    }
    return events;
  }

  it('sends the saved session with every request', async () => {
    respond.mockImplementation(async () => Response.json([]));
    await api.documents();
    await api.messages();
    const sessions = respond.mock.calls.map((call) =>
      new Headers(call[1]?.headers).get('X-Session-Id'),
    );
    expect(sessions).toEqual([
      localStorage.getItem('docchat-session'),
      localStorage.getItem('docchat-session'),
    ]);
    expect(sessions[0]).toMatch(/^[0-9a-f-]{36}$/);
  });

  it('deletes a document and the conversation', async () => {
    respond.mockImplementation(async () => new Response(null, { status: 204 }));
    await api.deleteDocument('a');
    await api.deleteMessages();
    expect(respond.mock.calls.map(([url, init]) => `${init?.method} ${url}`)).toEqual([
      'DELETE /api/documents/a',
      'DELETE /api/messages',
    ]);
  });

  it('reads steps, text and sources until done', async () => {
    respond.mockResolvedValue(
      new Response(
        'event:tool\ndata:{"text":"Searched"}\n\nevent:token\ndata:{"text":"14 days"}\n\nevent:sources\ndata:[]\n\nevent:done\ndata:{}\n\n',
      ),
    );
    expect(await ask()).toEqual([
      { kind: 'step', text: 'Searched' },
      { kind: 'text', text: '14 days' },
      { kind: 'sources', sources: [] },
    ]);
  });

  it('explains each kind of failure', async () => {
    respond.mockResolvedValueOnce(new Response('event:error\ndata:{"message":"Busy"}\n\n'));
    await expect(ask()).rejects.toThrow('Busy');
    respond.mockResolvedValueOnce(new Response('event:token\ndata:{"text":"Half"}\n\n'));
    await expect(ask()).rejects.toThrow('connection was lost');
    respond.mockResolvedValueOnce(Response.json({ detail: 'Not configured.' }, { status: 503 }));
    await expect(ask()).rejects.toThrow('Not configured.');
    respond.mockResolvedValueOnce(new Response('<html>', { status: 502 }));
    await expect(ask()).rejects.toThrow('Could not reach the server');
    respond.mockRejectedValueOnce(new TypeError('Failed to fetch'));
    await expect(ask()).rejects.toThrow('Could not reach the server');
  });
});
