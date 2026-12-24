/** jsdom cannot show dialogs, so this answers the way a browser does: set the value, then close. */
export function answerDialog(page: HTMLElement, value: 'yes' | 'cancel'): void {
  const dialog = page.querySelector<HTMLDialogElement>('app-confirm-dialog dialog')!;
  dialog.returnValue = value;
  dialog.dispatchEvent(new Event('close'));
}

export function button(page: HTMLElement, text: string): HTMLButtonElement {
  const found = [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === text);
  if (!found) {
    throw new Error(`No button "${text}"`);
  }
  return found;
}
