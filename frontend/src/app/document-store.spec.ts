import { TestBed } from '@angular/core/testing';

import { Api, ApiError, DocumentInfo } from './api';
import { DocumentStore, checkFile } from './document-store';

const doc = (id: string, status: DocumentInfo['status']): DocumentInfo => ({
  id,
  fileName: `${id}.pdf`,
  status,
  error: null,
  pageCount: 1,
  readFromImage: false,
});

describe('DocumentStore', () => {
  const api = { documents: vi.fn(), upload: vi.fn() };
  let store: DocumentStore;

  beforeEach(() => {
    vi.resetAllMocks();
    TestBed.configureTestingModule({ providers: [{ provide: Api, useValue: api }] });
    store = TestBed.inject(DocumentStore);
  });

  afterEach(() => vi.useRealTimers());

  it('checks again only while a document is processing', async () => {
    vi.useFakeTimers();
    api.documents.mockResolvedValueOnce([doc('a', 'PROCESSING')]);
    api.documents.mockRejectedValueOnce(new ApiError('offline'));
    api.documents.mockResolvedValue([doc('a', 'READY')]);
    await store.refresh();
    await vi.advanceTimersByTimeAsync(20_000);
    expect(api.documents).toHaveBeenCalledTimes(3);
    expect(store.ready().length).toBe(1);
  });

  it('names the documents to search only when some are unticked', async () => {
    api.documents.mockResolvedValue([doc('a', 'READY'), doc('b', 'READY'), doc('c', 'FAILED')]);
    await store.refresh();
    expect(store.searchIds()).toEqual([]);
    store.toggle('a');
    expect(store.searchIds()).toEqual(['b']);
    store.toggle('a');
    expect(store.searchIds()).toEqual([]);
  });

  it('uploads the good files and explains the others', async () => {
    api.documents.mockResolvedValue([]);
    api.upload.mockRejectedValueOnce(new ApiError('Only PDF'));
    await store.upload([
      new File(['x'], 'fake.pdf'),
      new File(['x'], 'song.mp3'),
      new File(['x'], 'ok.TXT'),
    ]);
    expect(api.upload).toHaveBeenCalledTimes(2);
    expect(store.problems()).toEqual([
      'fake.pdf: Only PDF',
      'song.mp3: Only PDF, Word (.docx), plain text, JPEG, PNG and WebP files are supported.',
    ]);
    expect(store.uploading()).toBe(0);
  });

  it('refuses empty and oversized files', () => {
    expect(checkFile(new File([], 'a.txt'))).toContain('empty');
    expect(checkFile(new File([new Uint8Array(10 * 1024 * 1024 + 1)], 'a.pdf'))).toContain('10 MB');
    expect(checkFile(new File(['x'], 'a.docx'))).toBeNull();
    expect(checkFile(new File(['x'], 'Photo.JPG'))).toBeNull();
  });
});
