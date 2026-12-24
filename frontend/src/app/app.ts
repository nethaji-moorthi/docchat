import { Component, inject } from '@angular/core';

import { ChatPanel } from './chat-panel';
import { ChatStore } from './chat-store';
import { DocumentPanel } from './document-panel';
import { DocumentStore } from './document-store';
import { Server } from './server';

@Component({
  selector: 'app-root',
  imports: [ChatPanel, DocumentPanel],
  templateUrl: './app.html',
  styleUrl: './app.css',
  host: {
    // A file dropped beside the upload area would otherwise replace the page.
    '(window:dragover)': '$event.preventDefault()',
    '(window:drop)': '$event.preventDefault()',
  },
})
export class App {
  private readonly documents = inject(DocumentStore);
  private readonly chat = inject(ChatStore);
  protected readonly server = inject(Server);

  constructor() {
    void this.start();
  }

  protected async start(): Promise<void> {
    if (await this.server.wake()) {
      await Promise.all([this.documents.refresh(), this.chat.load()]);
    }
  }
}
