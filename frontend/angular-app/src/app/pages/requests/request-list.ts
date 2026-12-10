import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { Router, RouterLink } from '@angular/router';

import { RequestQuery, RequestView, RequestsApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { REQUEST_STATUS } from '../../core/labels';
import { Page, RequestStatus, RequestSummary } from '../../core/models';
import { Toast } from '../../core/toast.service';
import { PersonPipe } from '../../shared/person.pipe';
import { StatusChip } from '../../shared/status-chip';

interface Tab {
  view: RequestView;
  label: string;
}

@Component({
  selector: 'app-request-list',
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatIconModule, MatPaginatorModule, MatSelectModule, MatTableModule, MatTabsModule, StatusChip, PersonPipe],
  templateUrl: './request-list.html',
})
export class RequestListPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(RequestsApi);
  private readonly router = inject(Router);
  private readonly toast = inject(Toast);
  readonly view = input<RequestView>();

  protected readonly statuses = Object.entries(REQUEST_STATUS) as [RequestStatus, string][];
  protected readonly types = toSignal(this.api.types(), { initialValue: [] });
  protected readonly page = signal<Page<RequestSummary> | null>(null);
  protected readonly tabs = computed<Tab[]>(() => {
    const t: Tab[] = [];
    if (this.auth.has('request:read:own')) {
      t.push({ view: 'MINE', label: 'Mes demandes' });
    }
    if (this.auth.has('request:read:assigned') || this.auth.has('request:assign')) {
      t.push({ view: 'ASSIGNED_TO_ME', label: 'Assignées à moi' });
    }
    if (this.auth.hasAny('request:read:department', 'request:read:all')) {
      t.push({ view: 'ALL', label: this.auth.has('request:read:all') ? 'Toutes les demandes' : 'Demandes de mon département' });
    }
    return t;
  });
  protected query: RequestQuery = { view: 'MINE', status: '', typeCode: '', unassigned: null, page: 0, size: 20 };
  protected tabIndex = 0;

  protected readonly columns = computed(() =>
    this.currentView() === 'MINE'
      ? ['reference', 'subject', 'status', 'assignee', 'updated']
      : ['reference', 'subject', 'status', 'requester', 'assignee', 'department', 'updated'],
  );
  private readonly currentView = signal<RequestView>('MINE');

  ngOnInit(): void {
    const tabs = this.tabs();
    const wanted = this.view();
    const fallback = tabs.find((t) => t.view === 'ALL') && !this.auth.has('request:create') ? 'ALL' : tabs[0]?.view;
    this.tabIndex = Math.max(0, tabs.findIndex((t) => t.view === (wanted ?? fallback)));
    this.select(this.tabIndex);
  }

  protected select(index: number): void {
    const tab = this.tabs()[index];
    if (!tab) {
      return;
    }
    this.tabIndex = index;
    this.query = { ...this.query, view: tab.view, page: 0, unassigned: null };
    this.currentView.set(tab.view);
    void this.router.navigate([], { queryParams: { view: tab.view }, replaceUrl: true });
    this.load();
  }

  protected search(): void {
    this.query.page = 0;
    this.load();
  }

  protected paginate(e: PageEvent): void {
    this.query.page = e.pageIndex;
    this.query.size = e.pageSize;
    this.load();
  }

  protected open(r: RequestSummary): void {
    void this.router.navigate(['/requests', r.id]);
  }

  private load(): void {
    this.api.list({ ...this.query, unassigned: this.query.unassigned || null }).subscribe({
      next: (p) => this.page.set(p),
      error: (e) => this.toast.error(e),
    });
  }
}
