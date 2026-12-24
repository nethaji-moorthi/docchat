import { Injectable } from '@angular/core';

import { API_ADDRESS } from './api-address';
import { readEvents } from './event-stream';

export interface DocumentInfo {
  id: string;
  fileName: string;
  status: 'PROCESSING' | 'READY' | 'FAILED';
  error: string | null;
  pageCount: number | null;
  /** AI read some of the text from a picture, so it may contain mistakes. */
  readFromImage: boolean;
}

/** A passage that an answer cited as [number]. The text is null once its document is deleted. */
export interface Source {
  number: number;
  documentId: string;
  fileName: string;
  page: number | null;
  text: string | null;
}

export interface SavedMessage {
  role: 'USER' | 'ASSISTANT';
  text: string;
  sources: Source[];
  steps: string[];
}

/** A step is something the model did to find the answer, such as a search. */
export type AnswerEvent =
  | { kind: 'text'; text: string }
  | { kind: 'step'; text: string }
  | { kind: 'sources'; sources: Source[] };

/** The message is written for the visitor. */
export class ApiError extends Error {}

const UNREACHABLE = 'Could not reach the server. Check your connection and try again.';

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly session = sessionId();

  /** 'elsewhere' means that DocChat is not offered in the visitor's region. */
  async status(signal: AbortSignal): Promise<'up' | 'elsewhere' | 'down'> {
    try {
      const status = await (await this.call('/status', { signal })).json();
      return status.status !== 'UP' ? 'down' : status.offered === false ? 'elsewhere' : 'up';
    } catch {
      return 'down';
    }
  }

  async documents(): Promise<DocumentInfo[]> {
    return (await this.call('/documents')).json();
  }

  async upload(file: File): Promise<void> {
    const body = new FormData();
    body.append('file', file);
    await this.call('/documents', { method: 'POST', body });
  }

  async messages(): Promise<SavedMessage[]> {
    return (await this.call('/messages')).json();
  }

  async deleteDocument(id: string): Promise<void> {
    await this.call(`/documents/${id}`, { method: 'DELETE' });
  }

  async deleteMessages(): Promise<void> {
    await this.call('/messages', { method: 'DELETE' });
  }

  ask(message: string, documentIds: string[], signal: AbortSignal): AsyncGenerator<AnswerEvent> {
    return this.stream('/chat', signal, { message, documentIds });
  }

  summarize(documentId: string, signal: AbortSignal): AsyncGenerator<AnswerEvent> {
    return this.stream(`/documents/${documentId}/summary`, signal);
  }

  /** EventSource cannot send POST requests or headers, so the stream is read from fetch. */
  private async *stream(
    path: string,
    signal: AbortSignal,
    body?: unknown,
  ): AsyncGenerator<AnswerEvent> {
    const response = await this.call(path, {
      method: 'POST',
      signal,
      headers: { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    try {
      for await (const event of readEvents(response.body!)) {
        const data = JSON.parse(event.data);
        if (event.name === 'token') {
          yield { kind: 'text', text: data.text };
        } else if (event.name === 'tool') {
          yield { kind: 'step', text: data.text };
        } else if (event.name === 'sources') {
          yield { kind: 'sources', sources: data };
        } else if (event.name === 'error') {
          throw new ApiError(data.message);
        } else if (event.name === 'done') {
          return;
        }
      }
    } catch (error) {
      throw signal.aborted || error instanceof ApiError ? error : new ApiError(UNREACHABLE);
    }
    throw new ApiError('The connection was lost before the answer was finished.');
  }

  private async call(path: string, init: RequestInit = {}): Promise<Response> {
    const headers = new Headers(init.headers);
    headers.set('X-Session-Id', this.session);
    headers.set('X-Time-Zone', Intl.DateTimeFormat().resolvedOptions().timeZone ?? '');
    let response: Response;
    try {
      response = await fetch(API_ADDRESS + path, { ...init, headers });
    } catch (error) {
      throw init.signal?.aborted ? error : new ApiError(UNREACHABLE);
    }
    if (!response.ok) {
      throw new ApiError(await explain(response));
    }
    return response;
  }
}

async function explain(response: Response): Promise<string> {
  if (response.status === 413 && response.url.endsWith('/documents')) {
    return 'The file is larger than 10 MB.';
  }
  const detail = await response.json().then(
    (problem) => problem.detail,
    () => null,
  );
  if (typeof detail === 'string') {
    return detail;
  }
  return response.status >= 500 ? UNREACHABLE : 'Something went wrong. Please try again.';
}

/** A random ID kept in this browser. It is the only thing that links a visitor to their documents. */
function sessionId(): string {
  const key = 'docchat-session';
  try {
    const id = localStorage.getItem(key) ?? crypto.randomUUID();
    localStorage.setItem(key, id);
    return id;
  } catch {
    // Storage can be blocked. The session then lasts until the page is closed.
    return crypto.randomUUID();
  }
}
