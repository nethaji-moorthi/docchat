import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';

import { DocumentInfo } from './api';
import { ChatStore } from './chat-store';
import { ConfirmDialog } from './confirm-dialog';
import { ACCEPTED, DocumentStore } from './document-store';

@Component({
  selector: 'app-document-panel',
  imports: [ConfirmDialog],
  templateUrl: './document-panel.html',
  styleUrl: './document-panel.css',
})
export class DocumentPanel {
  protected readonly store = inject(DocumentStore);
  protected readonly chat = inject(ChatStore);
  protected readonly accept = ACCEPTED.join(',');
  protected readonly dragging = signal(false);
  private readonly confirm = viewChild.required(ConfirmDialog);
  private readonly title = viewChild.required<ElementRef<HTMLElement>>('title');

  protected async delete(document: DocumentInfo): Promise<void> {
    const yes = await this.confirm().ask({
      title: `Delete ${document.fileName}?`,
      text: 'This deletes its text and the passages quoted from it. Earlier answers stay until you start a new chat.',
      action: 'Delete document',
    });
    if (yes && (await this.store.delete(document))) {
      this.chat.removePassages(document.id);
      // The button that had the focus is gone.
      this.title().nativeElement.focus();
    }
  }

  protected readyText({ pageCount, readFromImage }: DocumentInfo): string {
    const pages = pageCount ? `, ${pageCount} ${pageCount === 1 ? 'page' : 'pages'}` : '';
    return `Ready${pages}${readFromImage ? '. Read from an image, so check important details.' : ''}`;
  }

  protected choose(input: HTMLInputElement): void {
    void this.store.upload([...(input.files ?? [])]);
    // Lets the same file be chosen again after a problem
    input.value = '';
  }

  protected drop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    void this.store.upload([...(event.dataTransfer?.files ?? [])]);
  }
}
