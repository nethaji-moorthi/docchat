import { Injectable, inject, signal } from '@angular/core';

import { Api } from './api';

const TRY_MS = 10_000;
const PAUSE_MS = 2_000;
const SHOW_WAKING_MS = 2_500;
const GIVE_UP_MS = 180_000;

/** The free server sleeps when idle and needs a minute or more to start. */
@Injectable({ providedIn: 'root' })
export class Server {
  private readonly api = inject(Api);

  readonly state = signal<'checking' | 'waking' | 'ready' | 'down'>('checking');

  /** Resolves to true once the server answers. */
  async wake(): Promise<boolean> {
    this.state.set('checking');
    const started = Date.now();
    const slow = setTimeout(() => this.state.set('waking'), SHOW_WAKING_MS);
    try {
      while (Date.now() - started < GIVE_UP_MS) {
        if (await this.api.isUp(AbortSignal.timeout(TRY_MS))) {
          clearTimeout(slow);
          this.state.set('ready');
          return true;
        }
        await new Promise((resolve) => setTimeout(resolve, PAUSE_MS));
      }
      this.state.set('down');
      return false;
    } finally {
      clearTimeout(slow);
    }
  }
}
