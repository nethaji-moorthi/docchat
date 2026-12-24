import { TestBed } from '@angular/core/testing';

import { AnswerEvent, Api, ApiError, Source } from './api';
import { ChatPanel } from './chat-panel';
import { ChatStore } from './chat-store';
import { DocumentStore } from './document-store';
import { answerDialog, button } from './testing';

const SOURCE: Source = {
  number: 1,
  documentId: 'a',
  fileName: 'a.pdf',
  page: 3,
  text: 'Within 14 days',
};

describe('Chat', () => {
  const api = { ask: vi.fn(), messages: vi.fn(), documents: vi.fn(), deleteMessages: vi.fn() };
  let chat: ChatStore;

  beforeEach(async () => {
    vi.resetAllMocks();
    HTMLDialogElement.prototype.showModal = vi.fn();
    // jsdom has no layout, so it has no matchMedia.
    vi.stubGlobal('matchMedia', () => ({ matches: false }));
    TestBed.configureTestingModule({ providers: [{ provide: Api, useValue: api }] });
    chat = TestBed.inject(ChatStore);
    api.documents.mockResolvedValue([
      {
        id: 'a',
        fileName: 'a.pdf',
        status: 'READY',
        error: null,
        pageCount: 3,
        readFromImage: false,
      },
    ]);
  });

  afterEach(() => vi.unstubAllGlobals());

  async function* answer(...events: (AnswerEvent | Error)[]): AsyncGenerator<AnswerEvent> {
    for (const event of events) {
      if (event instanceof Error) {
        throw event;
      }
      yield event;
    }
  }

  it('sends a question, shows the answer and opens its source', async () => {
    await TestBed.inject(DocumentStore).refresh();
    api.ask.mockReturnValue(
      answer(
        { kind: 'step', text: 'Searched for "refunds"' },
        { kind: 'text', text: '14 ' },
        { kind: 'text', text: 'days [1]' },
        { kind: 'sources', sources: [SOURCE] },
      ),
    );
    const fixture = TestBed.createComponent(ChatPanel);
    const page = fixture.nativeElement as HTMLElement;
    const dialog = page.querySelector('dialog')!;
    await fixture.whenStable();
    const box = page.querySelector('textarea')!;
    box.value = ' When? ';
    box.dispatchEvent(new Event('input'));
    box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', shiftKey: true }));
    expect(api.ask).not.toHaveBeenCalled();
    box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    await vi.waitFor(() => expect(chat.exchanges()[0]?.state).toBe('done'));
    await fixture.whenStable();

    expect(api.ask).toHaveBeenCalledWith('When?', [], expect.anything());
    expect(page.querySelector('h3')?.textContent).toBe('When?');
    expect(page.querySelector('ol.steps')?.textContent.trim()).toBe('Searched for "refunds"');
    expect(page.querySelector('ol.sources button.link')?.textContent.trim()).toBe('a.pdf, page 3');
    expect(page.querySelector('[aria-live]')?.textContent).toBe('14 days [1]');
    page.querySelector<HTMLButtonElement>('app-answer-text button')!.click();
    await fixture.whenStable();
    expect(dialog.showModal).toHaveBeenCalled();
    expect(dialog.querySelector('blockquote')?.textContent).toBe('Within 14 days');
  });

  it('cannot ask without a ready document', async () => {
    const fixture = TestBed.createComponent(ChatPanel);
    await fixture.whenStable();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
        'button[type=submit]',
      )!.disabled,
    ).toBe(true);
  });

  it('keeps a failed question so it can be tried again', async () => {
    api.ask.mockReturnValueOnce(
      answer({ kind: 'text', text: 'Half' }, new ApiError('The free AI limit')),
    );
    api.ask.mockReturnValueOnce(answer({ kind: 'text', text: 'Whole' }));
    await chat.ask('Q');
    expect(chat.exchanges()).toMatchObject([{ state: 'failed', problem: 'The free AI limit' }]);
    await chat.retry(chat.exchanges()[0]);
    expect(chat.exchanges()).toMatchObject([{ question: 'Q', state: 'done', answer: 'Whole' }]);
  });

  it('stops an answer without calling it a failure', async () => {
    api.ask.mockImplementation(async function* (_q: string, _ids: string[], signal: AbortSignal) {
      yield { kind: 'text', text: 'Half' };
      await new Promise((_, reject) =>
        signal.addEventListener('abort', () => reject(new Error('aborted'))),
      );
    });
    const asking = chat.ask('Q');
    await vi.waitFor(() => expect(chat.exchanges()[0].answer).toBe('Half'));
    chat.stop();
    await asking;
    expect(chat.exchanges()).toMatchObject([{ state: 'stopped', problem: '' }]);
    expect(chat.busy()).toBe(false);
  });

  it('shows the earlier conversation', async () => {
    api.messages.mockResolvedValue([
      { role: 'USER', text: 'Q1', sources: [], steps: [] },
      { role: 'ASSISTANT', text: 'A1 [1]', sources: [SOURCE], steps: ['Read a.pdf'] },
    ]);
    await chat.load();
    expect(chat.exchanges()).toMatchObject([
      { question: 'Q1', answer: 'A1 [1]', sources: [SOURCE], steps: ['Read a.pdf'], state: 'done' },
    ]);
  });

  it('starts a new chat only after confirmation', async () => {
    api.ask.mockReturnValue(answer({ kind: 'text', text: 'A' }));
    const fixture = TestBed.createComponent(ChatPanel);
    const page = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    expect(button(page, 'New chat').disabled).toBe(true);
    await chat.ask('Q');
    await fixture.whenStable();

    button(page, 'New chat').click();
    answerDialog(page, 'cancel');
    await fixture.whenStable();
    expect(api.deleteMessages).not.toHaveBeenCalled();

    button(page, 'New chat').click();
    answerDialog(page, 'yes');
    await vi.waitFor(() => expect(chat.exchanges()).toEqual([]));
    await fixture.whenStable();
    expect(api.deleteMessages).toHaveBeenCalledOnce();
    expect(page.querySelector('article')).toBeNull();
  });

  it('keeps the conversation if the server could not delete it', async () => {
    api.ask.mockReturnValue(answer({ kind: 'text', text: 'A' }));
    api.deleteMessages.mockRejectedValue(new ApiError('Could not reach the server.'));
    await chat.ask('Q');
    await chat.startAgain();
    expect(chat.exchanges()).toHaveLength(1);
    expect(chat.problem()).toBe('Could not reach the server.');
  });
});
