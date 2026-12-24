import { TestBed } from '@angular/core/testing';

import { Api, ApiError, DocumentInfo } from './api';
import { ChatStore } from './chat-store';
import { DocumentPanel } from './document-panel';
import { DocumentStore } from './document-store';
import { answerDialog, button } from './testing';

const HANDBOOK: DocumentInfo = {
  id: 'a',
  fileName: 'handbook.pdf',
  status: 'READY',
  error: null,
  pageCount: 5,
  readFromImage: false,
};

describe('DocumentPanel', () => {
  const api = { documents: vi.fn(), deleteDocument: vi.fn(), messages: vi.fn() };

  beforeEach(() => {
    vi.resetAllMocks();
    HTMLDialogElement.prototype.showModal = vi.fn();
    TestBed.configureTestingModule({ providers: [{ provide: Api, useValue: api }] });
  });

  async function show(...documents: DocumentInfo[]) {
    api.documents.mockResolvedValue(documents);
    await TestBed.inject(DocumentStore).refresh();
    const fixture = TestBed.createComponent(DocumentPanel);
    document.body.append(fixture.nativeElement);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('always shows the warning about confidential files', async () => {
    const { page } = await show();
    const warning = page.querySelector('.warning[role=note]');
    expect(warning?.textContent.trim().replace(/\s+/g, ' ')).toBe(
      'Do not upload confidential files. Google may use the text to improve its products.',
    );
  });

  it('says when files are deleted and where the text goes', async () => {
    const { page } = await show();
    const note = page.querySelector('details')!;
    expect(note.querySelector('summary')?.textContent).toContain('deleted after 24 hours');
    expect(note.textContent).toContain('sent to Google Gemini');
  });

  it('deletes a document, and its passages, only after confirmation', async () => {
    api.messages.mockResolvedValue([
      { role: 'USER', text: 'Q', sources: [], steps: [] },
      {
        role: 'ASSISTANT',
        text: 'A [1]',
        sources: [{ number: 1, documentId: 'a', fileName: 'handbook.pdf', page: 3, text: 'Quote' }],
        steps: [],
      },
    ]);
    const chat = TestBed.inject(ChatStore);
    await chat.load();
    const { fixture, page } = await show(HANDBOOK);

    button(page, 'Delete').click();
    await fixture.whenStable();
    expect(page.querySelector('dialog')?.textContent).toContain('Delete handbook.pdf?');
    answerDialog(page, 'cancel');
    await fixture.whenStable();
    expect(api.deleteDocument).not.toHaveBeenCalled();

    button(page, 'Delete').click();
    answerDialog(page, 'yes');
    await vi.waitFor(() => expect(TestBed.inject(DocumentStore).documents()).toEqual([]));
    await fixture.whenStable();
    expect(api.deleteDocument).toHaveBeenCalledExactlyOnceWith('a');
    expect(chat.exchanges()[0].sources[0]).toMatchObject({ fileName: 'handbook.pdf', text: null });
    expect(document.activeElement?.id).toBe('documents-title');
  });

  it('keeps the document and says why if it cannot be deleted', async () => {
    api.deleteDocument.mockRejectedValue(new ApiError('Could not reach the server.'));
    const { fixture, page } = await show(HANDBOOK);
    button(page, 'Delete').click();
    answerDialog(page, 'yes');
    await vi.waitFor(() => expect(TestBed.inject(DocumentStore).problems()).toHaveLength(1));
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')?.textContent).toContain(
      'Could not reach the server.',
    );
    expect(page.querySelector('.name')?.textContent).toBe('handbook.pdf');
  });

  it('says when AI read the text from an image', async () => {
    const { page } = await show(HANDBOOK, { ...HANDBOOK, id: 'b', readFromImage: true });
    const details = [...page.querySelectorAll('.detail')].map((d) => d.textContent);
    expect(details).toEqual([
      'Ready, 5 pages',
      'Ready, 5 pages. Read from an image, so check important details.',
    ]);
  });

  it('lets a failed document be deleted, but not summarized', async () => {
    const { page } = await show({ ...HANDBOOK, status: 'FAILED', error: 'No text was found.' });
    expect(page.textContent).toContain('No text was found.');
    expect(button(page, 'Delete').disabled).toBe(false);
    expect(() => button(page, 'Summarize')).toThrow();
  });
});
