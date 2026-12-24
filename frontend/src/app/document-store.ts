import { Injectable, computed, inject, signal } from '@angular/core';

import { Api, ApiError, DocumentInfo } from './api';

const MAX_BYTES = 10 * 1024 * 1024;
const POLL_MS = 2000;
export const ACCEPTED = ['.pdf', '.docx', '.txt', '.jpg', '.jpeg', '.png', '.webp'];
export const SAMPLE_NAME = 'sunrise-bikes-handbook.pdf';

@Injectable({ providedIn: 'root' })
export class DocumentStore {
  private readonly api = inject(Api);
  private readonly unselected = signal<ReadonlySet<string>>(new Set());
  private timer?: ReturnType<typeof setTimeout>;

  readonly documents = signal<DocumentInfo[]>([]);
  readonly uploading = signal(0);
  readonly problems = signal<string[]>([]);

  readonly ready = computed(() => this.documents().filter((d) => d.status === 'READY'));
  readonly selected = computed(() => this.ready().filter((d) => this.isSelected(d.id)));
  readonly hasSample = computed(() =>
    this.documents().some((d) => d.fileName === SAMPLE_NAME && d.status !== 'FAILED'),
  );
  readonly sampleReady = computed(() => this.selected().some((d) => d.fileName === SAMPLE_NAME));

  isSelected(id: string): boolean {
    return !this.unselected().has(id);
  }

  toggle(id: string): void {
    this.unselected.update((ids) => {
      const next = new Set(ids);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  /** An empty list means all documents, so the usual case stays correct if one finishes meanwhile. */
  searchIds(): string[] {
    const selected = this.selected();
    return selected.length === this.ready().length ? [] : selected.map((d) => d.id);
  }

  /** Loads the list, and again every two seconds, but only while something is processing. */
  async refresh(): Promise<void> {
    clearTimeout(this.timer);
    let again = this.documents().some((d) => d.status === 'PROCESSING');
    try {
      const documents = await this.api.documents();
      this.documents.set(documents);
      again = documents.some((d) => d.status === 'PROCESSING');
    } catch (error) {
      if (!again) {
        this.problems.update((all) => [...all, messageOf(error)]);
      }
    }
    clearTimeout(this.timer);
    if (again) {
      this.timer = setTimeout(() => void this.refresh(), POLL_MS);
    }
  }

  async upload(files: Iterable<File>): Promise<void> {
    this.problems.set([]);
    for (const file of files) {
      const problem = checkFile(file);
      if (problem) {
        this.addProblem(file.name, problem);
        continue;
      }
      this.uploading.update((n) => n + 1);
      try {
        await this.api.upload(file);
      } catch (error) {
        this.addProblem(file.name, messageOf(error));
      } finally {
        this.uploading.update((n) => n - 1);
      }
      await this.refresh();
    }
  }

  /** Returns false, and says why, if the document is still there. */
  async delete(document: DocumentInfo): Promise<boolean> {
    this.problems.set([]);
    try {
      await this.api.deleteDocument(document.id);
    } catch (error) {
      this.addProblem(document.fileName, messageOf(error));
      return false;
    }
    this.documents.update((all) => all.filter((d) => d.id !== document.id));
    return true;
  }

  async uploadSample(): Promise<void> {
    try {
      const response = await fetch(SAMPLE_NAME);
      if (!response.ok) {
        throw new Error('Sample missing');
      }
      await this.upload([new File([await response.blob()], SAMPLE_NAME)]);
    } catch {
      this.addProblem(SAMPLE_NAME, 'The sample could not be loaded.');
    }
  }

  private addProblem(fileName: string, problem: string): void {
    this.problems.update((all) => [...all, `${fileName}: ${problem}`]);
  }
}

/** Quick checks that save an upload. The server checks again, from the content. */
export function checkFile(file: File): string | null {
  if (!ACCEPTED.some((type) => file.name.toLowerCase().endsWith(type))) {
    return 'Only PDF, Word (.docx), plain text, JPEG, PNG and WebP files are supported.';
  }
  if (file.size > MAX_BYTES) {
    return 'The file is larger than 10 MB.';
  }
  return file.size === 0 ? 'The file is empty.' : null;
}

export function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.';
}
