import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { catchError, map, of } from 'rxjs';

import { AuditApi, ReportsApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../core/errors';
import { REQUEST_STATUS } from '../../core/labels';
import { AuditEntry, DayCount, ReportOverview, RequestStatus } from '../../core/models';

interface Tile {
  label: string;
  value: string;
  hint?: string;
  link?: string;
  icon: string;
}

interface Bar {
  key: string;
  label: string;
  count: number;
}

/** Statistics from the Reporting Service (README §4.6), plus the latest audit events. */
@Component({
  selector: 'app-dashboard',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule],
  providers: [DecimalPipe],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class DashboardPage {
  protected readonly auth = inject(AuthService);
  private readonly reports = inject(ReportsApi);
  private readonly audit = inject(AuditApi);
  private readonly number = inject(DecimalPipe);

  protected readonly report = signal<ReportOverview | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly recent = signal<AuditEntry[]>([]);
  protected readonly canReport = this.auth.hasAny('report:read:all', 'report:read:department');

  protected readonly tiles = computed<Tile[]>(() => {
    const r = this.report();
    if (!r) {
      return [];
    }
    const n = (v: number) => this.number.transform(v, '1.0-0') ?? String(v);
    const tiles: Tile[] = [];
    if (r.scope.all) {
      tiles.push({
        label: 'Utilisateurs', value: n(r.users.total), icon: 'group', link: '/admin/users',
        hint: `${n(r.users.byType['STUDENT'] ?? 0)} étudiants · ${n(r.users.byAccountStatus['PENDING_ACTIVATION'] ?? 0)} en attente d’activation`,
      });
    }
    const failed = r.documents.byIndexingStatus['FAILED'] ?? 0;
    const pending = r.documents.byIndexingStatus['PENDING'] ?? 0;
    tiles.push({
      label: 'Documents', value: n(r.documents.total), icon: 'description', link: '/documents',
      hint: failed ? `${n(failed)} en échec d’indexation` : pending ? `${n(pending)} en cours d’indexation` : 'tous indexés',
    });
    tiles.push({ label: 'Demandes en cours', value: n(r.requests.open), hint: 'soumises, en examen ou en attente', link: '/requests', icon: 'assignment' });
    tiles.push({ label: 'Non assignées', value: n(r.requests.unassigned), hint: 'demandes en cours à répartir', link: '/requests', icon: 'person_off' });
    const hours = r.requests.averageDecisionHours;
    tiles.push({
      label: 'Délai moyen de décision', icon: 'schedule',
      value: hours === null ? '—' : hours < 1 ? `${Math.max(1, Math.round(hours * 60))} min` : hours < 48 ? `${this.number.transform(hours, '1.0-1')} h` : `${this.number.transform(hours / 24, '1.0-1')} j`,
      hint: `${n(r.requests.decided)} demandes approuvées ou refusées`,
    });
    if (r.assistant) {
      tiles.push({
        label: `Questions à l’assistant (${r.periodDays} j)`, value: n(r.assistant.questions), icon: 'smart_toy',
        hint: `${n(r.assistant.noContext)} sans réponse dans les documents`,
      });
    }
    return tiles;
  });

  protected readonly byStatus = computed<Bar[]>(() => {
    const r = this.report();
    return r ? (Object.keys(REQUEST_STATUS) as RequestStatus[]).map((s) => ({ key: s, label: REQUEST_STATUS[s], count: r.requests.byStatus[s] ?? 0 })) : [];
  });

  protected readonly byType = computed<Bar[]>(() =>
    (this.report()?.requests.byType ?? []).map((t) => ({ key: t.code, label: t.label || t.code, count: t.count })),
  );

  protected readonly perDay = computed<DayCount[]>(() => this.report()?.requests.submittedPerDay ?? []);
  protected readonly perDayMax = computed(() => Math.max(1, ...this.perDay().map((d) => d.count)));
  protected readonly perDayTotal = computed(() => this.perDay().reduce((a, d) => a + d.count, 0));

  constructor() {
    if (this.canReport) {
      this.reports.overview(30).subscribe({
        next: (r) => this.report.set(r),
        error: (e) => this.error.set(errorMessage(e, 'Statistiques indisponibles pour le moment.')),
      });
    }
    if (this.auth.hasAny('audit:read:all', 'audit:read:department')) {
      this.audit.search({ size: 8 }).pipe(map((p) => p.content), catchError(() => of([] as AuditEntry[])))
        .subscribe((entries) => this.recent.set(entries));
    }
  }

  /** Bar length relative to the largest bar of its list; an empty value draws nothing. */
  protected width(count: number, bars: Bar[]): string {
    const max = Math.max(1, ...bars.map((b) => b.count));
    return count === 0 ? '0' : `max(2px, ${(count / max) * 100}%)`;
  }

  protected height(count: number): string {
    return count === 0 ? '0' : `max(2px, ${(count / this.perDayMax()) * 100}%)`;
  }
}
