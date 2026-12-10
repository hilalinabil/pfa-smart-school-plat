import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { Observable, forkJoin, map, of } from 'rxjs';
import { catchError } from 'rxjs/operators';

import { AuditApi, DocumentsApi, RequestsApi, UsersApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { REQUEST_STATUS } from '../../core/labels';
import { AuditEntry, Page, RequestStatus } from '../../core/models';

const STATUSES = Object.keys(REQUEST_STATUS) as RequestStatus[];
const OPEN_STATUSES: RequestStatus[] = ['SUBMITTED', 'UNDER_REVIEW', 'NEED_MORE_INFORMATION'];

/** Number of items behind a paged query (size 1), or null if not allowed / failed. */
function total(page$: Observable<Page<unknown>>): Observable<number | null> {
  return page$.pipe(
    map((p) => p.totalElements),
    catchError(() => of(null)),
  );
}

interface Tile {
  label: string;
  value: number | null;
  hint?: string;
  link?: string;
  icon: string;
}

/**
 * Overview from the existing services (counts through their list APIs). The Reporting Service
 * (README §4.6) will replace these counts with its read models.
 */
@Component({
  selector: 'app-dashboard',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class DashboardPage {
  protected readonly auth = inject(AuthService);
  private readonly users = inject(UsersApi);
  private readonly docs = inject(DocumentsApi);
  private readonly requests = inject(RequestsApi);
  private readonly audit = inject(AuditApi);

  protected readonly tiles = signal<Tile[]>([]);
  protected readonly byStatus = signal<{ status: RequestStatus; label: string; count: number }[]>([]);
  protected readonly recent = signal<AuditEntry[]>([]);
  protected readonly maxCount = computed(() => Math.max(1, ...this.byStatus().map((s) => s.count)));
  protected readonly loading = signal(true);

  constructor() {
    const can = (p: string[]) => this.auth.hasAny(...p);
    const none = of(null);
    const readsRequests = can(['request:read:all', 'request:read:department']);
    forkJoin({
      users: can(['user:read:all']) ? total(this.users.search({ size: 1 })) : none,
      students: can(['user:read:all']) ? total(this.users.search({ type: 'STUDENT', size: 1 })) : none,
      documents: can(['document:read:public', 'document:read:restricted']) ? total(this.docs.search({ size: 1 })) : none,
      failed: can(['document:update']) ? total(this.docs.search({ indexingStatus: 'FAILED', size: 1 })) : none,
      // Only open requests need an assignee; the API filters on one status at a time.
      unassigned: readsRequests
        ? forkJoin(OPEN_STATUSES.map((s) => total(this.requests.list({ view: 'ALL', status: s, unassigned: true, size: 1 })))).pipe(
            map((counts) => counts.reduce<number>((a, b) => a + (b ?? 0), 0)),
          )
        : none,
      statuses: readsRequests
        ? forkJoin(STATUSES.map((s) => total(this.requests.list({ view: 'ALL', status: s, size: 1 }))))
        : of([] as (number | null)[]),
      audit: can(['audit:read:all', 'audit:read:department'])
        ? this.audit.search({ size: 8 }).pipe(
            map((p) => p.content),
            catchError(() => of([] as AuditEntry[])),
          )
        : of([] as AuditEntry[]),
    }).subscribe((r) => {
      const open = OPEN_STATUSES
        .map((s) => r.statuses[STATUSES.indexOf(s)] ?? 0)
        .reduce((a, b) => a + b, 0);
      const tiles: Tile[] = [];
      if (r.users !== null) {
        tiles.push({ label: 'Utilisateurs', value: r.users, hint: `dont ${r.students ?? 0} étudiants`, link: '/admin/users', icon: 'group' });
      }
      if (r.documents !== null) {
        tiles.push({ label: 'Documents', value: r.documents, hint: r.failed ? `${r.failed} en échec d’indexation` : 'tous indexés ou en cours', link: '/documents', icon: 'description' });
      }
      if (readsRequests) {
        tiles.push({ label: 'Demandes en cours', value: open, hint: 'soumises, en examen ou en attente', link: '/requests', icon: 'assignment' });
        tiles.push({ label: 'Non assignées', value: r.unassigned, hint: 'à répartir', link: '/requests', icon: 'person_off' });
      }
      this.tiles.set(tiles);
      this.byStatus.set(STATUSES.map((s, i) => ({ status: s, label: REQUEST_STATUS[s], count: r.statuses[i] ?? 0 })));
      this.recent.set(r.audit);
      this.loading.set(false);
    });
  }

  protected width(count: number): string {
    return `${(count / this.maxCount()) * 100}%`;
  }
}
