import { Injectable, computed, inject, signal } from '@angular/core';

import { AnswerEvent, Api, DocumentInfo, Source } from './api';
import { DocumentStore, messageOf } from './document-store';

export interface Exchange {
  id: number;
  question: string;
  answer: string;
  sources: Source[];
  steps: string[];
  state: 'streaming' | 'done' | 'stopped' | 'failed';
  problem: string;
}

type Run = (signal: AbortSignal) => AsyncGenerator<AnswerEvent>;

@Injectable({ providedIn: 'root' })
export class ChatStore {
  private readonly api = inject(Api);
  private readonly documents = inject(DocumentStore);
  private readonly runs = new Map<number, Run>();
  private nextId = 1;
  private current?: AbortController;

  readonly exchanges = signal<Exchange[]>([]);
  readonly busy = computed(() => this.exchanges().some((e) => e.state === 'streaming'));
  /** A problem with the conversation as a whole, not with one answer */
  readonly problem = signal('');

  /** Shows the earlier conversation after a page refresh. */
  async load(): Promise<void> {
    this.problem.set('');
    try {
      const earlier: Exchange[] = [];
      for (const message of await this.api.messages()) {
        if (message.role === 'USER') {
          earlier.push(this.newExchange(message.text, 'done'));
        } else if (earlier.length) {
          const { text: answer, sources, steps } = message;
          Object.assign(earlier.at(-1)!, { answer, sources, steps });
        }
      }
      this.exchanges.set(earlier);
    } catch (error) {
      this.problem.set(messageOf(error));
    }
  }

  ask(question: string): Promise<void> {
    const documentIds = this.documents.searchIds();
    return this.start(question, (signal) => this.api.ask(question, documentIds, signal));
  }

  summarize(document: DocumentInfo): Promise<void> {
    return this.start(`Summarize ${document.fileName}`, (signal) =>
      this.api.summarize(document.id, signal),
    );
  }

  /** Deletes the conversation on the server too, or it would return after a refresh. */
  async startAgain(): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.problem.set('');
    try {
      await this.api.deleteMessages();
      this.runs.clear();
      this.exchanges.set([]);
    } catch (error) {
      this.problem.set(messageOf(error));
    }
  }

  /** Matches what the server does to saved answers when a document is deleted. */
  removePassages(documentId: string): void {
    this.exchanges.update((all) =>
      all.map((e) => ({
        ...e,
        sources: e.sources.map((s) => (s.documentId === documentId ? { ...s, text: null } : s)),
      })),
    );
  }

  retry(exchange: Exchange): Promise<void> {
    const run = this.runs.get(exchange.id);
    if (!run || this.busy()) {
      return Promise.resolve();
    }
    this.exchanges.update((all) => all.filter((e) => e.id !== exchange.id));
    return this.start(exchange.question, run);
  }

  stop(): void {
    this.current?.abort();
  }

  private async start(question: string, run: Run): Promise<void> {
    if (this.busy()) {
      return;
    }
    const exchange = this.newExchange(question, 'streaming');
    const { id } = exchange;
    const { signal } = (this.current = new AbortController());
    this.runs.set(id, run);
    this.exchanges.update((all) => [...all, exchange]);
    try {
      for await (const event of run(signal)) {
        this.change(id, (e) => afterEvent(e, event));
      }
      this.runs.delete(id);
      this.change(id, () => ({ state: 'done' }));
    } catch (error) {
      this.change(id, () =>
        signal.aborted ? { state: 'stopped' } : { state: 'failed', problem: messageOf(error) },
      );
    }
  }

  private change(id: number, update: (exchange: Exchange) => Partial<Exchange>): void {
    this.exchanges.update((all) => all.map((e) => (e.id === id ? { ...e, ...update(e) } : e)));
  }

  private newExchange(question: string, state: Exchange['state']): Exchange {
    return { id: this.nextId++, question, answer: '', sources: [], steps: [], state, problem: '' };
  }
}

function afterEvent(exchange: Exchange, event: AnswerEvent): Partial<Exchange> {
  switch (event.kind) {
    case 'text':
      return { answer: exchange.answer + event.text };
    case 'step':
      return { steps: [...exchange.steps, event.text] };
    case 'sources':
      return { sources: event.sources };
  }
}
