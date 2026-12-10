import { Injectable, inject, signal } from '@angular/core';

import { NotificationsApi } from '../core/api';

/** Unread notification count for the bell, polled while the shell is shown. */
@Injectable({ providedIn: 'root' })
export class UnreadCount {
  private readonly api = inject(NotificationsApi);
  private timer: ReturnType<typeof setInterval> | null = null;
  readonly count = signal(0);

  start(everyMs = 30_000): void {
    this.stop();
    this.refresh();
    this.timer = setInterval(() => this.refresh(), everyMs);
  }

  stop(): void {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }

  refresh(): void {
    this.api.unreadCount().subscribe({ next: (n) => this.count.set(n), error: () => undefined });
  }
}
