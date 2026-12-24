import { Component, ElementRef, signal, viewChild } from '@angular/core';

interface Question {
  title: string;
  text: string;
  action: string;
}

/** Asks before something is deleted. Escape and Cancel both mean no. */
@Component({
  selector: 'app-confirm-dialog',
  template: `
    <dialog #dialog aria-labelledby="confirm-title" (close)="close()">
      @if (question(); as q) {
        <h2 id="confirm-title">{{ q.title }}</h2>
        <p>{{ q.text }}</p>
        <form method="dialog">
          <button value="cancel">Cancel</button>
          <button value="yes" class="danger">{{ q.action }}</button>
        </form>
      }
    </dialog>
  `,
  styles: `
    h2 {
      margin: 0 0 0.5rem;
      font-size: 1.05rem;
      overflow-wrap: anywhere;
    }

    p {
      margin: 0 0 1rem;
    }

    form {
      display: flex;
      flex-wrap: wrap;
      justify-content: flex-end;
      gap: 0.6rem;
    }
  `,
})
export class ConfirmDialog {
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private answer?: (yes: boolean) => void;

  protected readonly question = signal<Question | null>(null);

  ask(question: Question): Promise<boolean> {
    const dialog = this.dialog().nativeElement;
    // Escape keeps the previous answer, so an old "yes" must not be left behind.
    dialog.returnValue = '';
    this.question.set(question);
    dialog.showModal();
    return new Promise((resolve) => (this.answer = resolve));
  }

  protected close(): void {
    this.answer?.(this.dialog().nativeElement.returnValue === 'yes');
    this.question.set(null);
  }
}
