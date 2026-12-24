import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';

import { AnswerText, placeOf } from './answer-text';
import { Source } from './api';
import { ChatStore } from './chat-store';
import { ConfirmDialog } from './confirm-dialog';
import { DocumentStore } from './document-store';

/** The same condition as in the styles: the documents are above the chat, not beside it. */
const STACKED = '(max-width: 760px)';

@Component({
  selector: 'app-chat-panel',
  imports: [AnswerText, ConfirmDialog],
  templateUrl: './chat-panel.html',
  styleUrl: './chat-panel.css',
})
export class ChatPanel {
  protected readonly chat = inject(ChatStore);
  protected readonly documents = inject(DocumentStore);
  protected readonly sampleQuestions = [
    'How long until I get my money back?',
    'What does the warranty not cover?',
    'How often should I oil the chain?',
  ];

  protected readonly placeOf = placeOf;
  protected readonly question = signal('');
  protected readonly source = signal<Source | null>(null);
  protected readonly canAsk = computed(
    () => this.documents.selected().length > 0 && !this.chat.busy(),
  );

  /** Screen readers hear each finished answer once, not every piece of it. */
  protected readonly announcement = computed(() => {
    const last = this.chat.exchanges().at(-1);
    return last?.state === 'done'
      ? last.answer
      : last?.state === 'streaming'
        ? 'Writing an answer'
        : '';
  });

  private readonly log = viewChild.required<ElementRef<HTMLElement>>('log');
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private readonly confirm = viewChild.required(ConfirmDialog);
  private readonly box = viewChild.required<ElementRef<HTMLTextAreaElement>>('box');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private following = true;

  constructor() {
    effect(() => {
      if (this.chat.busy()) {
        this.following = true;
        this.showChat();
      }
    });
    // Follows the answer as it grows, unless the reader has scrolled up.
    effect(() => {
      this.chat.exchanges();
      if (this.following) {
        requestAnimationFrame(() => {
          const log = this.log().nativeElement;
          log.scrollTop = log.scrollHeight;
        });
      }
    });
  }

  /** On a phone the documents are above the chat, so a new answer may start out of sight. */
  private showChat(): void {
    if (matchMedia(STACKED).matches) {
      this.host.nativeElement.scrollIntoView({ block: 'start', behavior: 'smooth' });
    }
  }

  protected onScroll(): void {
    const log = this.log().nativeElement;
    this.following = log.scrollHeight - log.scrollTop - log.clientHeight < 80;
  }

  protected send(event?: Event): void {
    event?.preventDefault();
    const question = this.question().trim();
    if (question && this.canAsk()) {
      this.question.set('');
      this.ask(question);
    }
  }

  protected async startAgain(): Promise<void> {
    const yes = await this.confirm().ask({
      title: 'Start a new chat?',
      text: 'This deletes the questions and answers shown here. Your documents stay.',
      action: 'Delete and start again',
    });
    if (yes) {
      await this.chat.startAgain();
      this.box().nativeElement.focus();
    }
  }

  protected ask(question: string): void {
    void this.chat.ask(question);
  }

  /** Enter sends. Shift+Enter starts a new line, and Enter also confirms words in some keyboards. */
  protected onEnter(event: Event): void {
    const key = event as KeyboardEvent;
    if (!key.shiftKey && !key.isComposing) {
      this.send(event);
    }
  }

  protected open(source: Source): void {
    this.source.set(source);
    this.dialog().nativeElement.showModal();
  }
}
