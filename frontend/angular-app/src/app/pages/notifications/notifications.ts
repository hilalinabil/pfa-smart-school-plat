import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { NotificationsApi } from '../../core/api';
import { NOTIFICATION_CATEGORY } from '../../core/labels';
import { AppNotification, Page, Preference } from '../../core/models';
import { Toast } from '../../core/toast.service';
import { UnreadCount } from '../../layout/unread.service';

const ICONS: Record<string, string> = { ACCOUNT: 'person', DOCUMENT_INDEXING: 'description', REQUEST: 'assignment' };

@Component({
  selector: 'app-notifications',
  imports: [DatePipe, FormsModule, MatButtonModule, MatButtonToggleModule, MatIconModule, MatPaginatorModule, MatSlideToggleModule],
  templateUrl: './notifications.html',
  styleUrl: './notifications.scss',
})
export class NotificationsPage {
  private readonly api = inject(NotificationsApi);
  private readonly toast = inject(Toast);
  private readonly router = inject(Router);
  private readonly unread = inject(UnreadCount);

  protected readonly categories = NOTIFICATION_CATEGORY;
  protected readonly icons = ICONS;
  protected readonly page = signal<Page<AppNotification> | null>(null);
  protected readonly preferences = signal<Preference[]>([]);
  protected unreadOnly = false;
  private pageIndex = 0;
  private pageSize = 20;

  constructor() {
    this.load();
    this.api.preferences().subscribe({ next: (p) => this.preferences.set(p), error: (e) => this.toast.error(e) });
  }

  protected load(): void {
    this.api.list(this.unreadOnly, this.pageIndex, this.pageSize).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.toast.error(e),
    });
  }

  protected filter(unreadOnly: boolean): void {
    this.unreadOnly = unreadOnly;
    this.pageIndex = 0;
    this.load();
  }

  protected paginate(e: PageEvent): void {
    this.pageIndex = e.pageIndex;
    this.pageSize = e.pageSize;
    this.load();
  }

  protected async open(n: AppNotification): Promise<void> {
    if (!n.readAt) {
      await this.markRead(n);
    }
    if (n.link) {
      await this.router.navigateByUrl(n.link);
    }
  }

  protected async markRead(n: AppNotification): Promise<void> {
    try {
      const updated = await firstValueFrom(this.api.markRead(n.id));
      this.page.update((p) => p && { ...p, content: p.content.map((x) => (x.id === n.id ? updated : x)) });
      this.unread.refresh();
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async markAll(): Promise<void> {
    try {
      await firstValueFrom(this.api.markAllRead());
      this.load();
      this.unread.refresh();
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async toggle(p: Preference, enabled: boolean): Promise<void> {
    try {
      this.preferences.set(await firstValueFrom(this.api.savePreferences([{ category: p.category, enabled }])));
      this.toast.ok('Préférence enregistrée.');
    } catch (e) {
      this.toast.error(e);
    }
  }
}
