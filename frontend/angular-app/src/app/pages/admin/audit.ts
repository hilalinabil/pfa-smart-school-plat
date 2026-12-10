import { DatePipe, JsonPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';

import { AuditApi, AuditQuery } from '../../core/api';
import { AuditEntry, Page } from '../../core/models';
import { Toast } from '../../core/toast.service';

@Component({
  selector: 'app-audit',
  imports: [DatePipe, JsonPipe, FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule],
  template: `
    <div class="page">
      <div class="page-header"><h1>Journal d'audit</h1></div>
      <form class="filters" (ngSubmit)="search()">
        <mat-form-field><mat-label>Type d'événement</mat-label><input matInput [(ngModel)]="query.eventType" name="eventType" placeholder="ex. RequestStatusChanged" /></mat-form-field>
        <mat-form-field><mat-label>Auteur (ID)</mat-label><input matInput [(ngModel)]="query.actorId" name="actorId" /></mat-form-field>
        <mat-form-field><mat-label>Objet (ID)</mat-label><input matInput [(ngModel)]="query.subjectId" name="subjectId" /></mat-form-field>
        <mat-form-field><mat-label>Département</mat-label><input matInput [(ngModel)]="query.departmentCode" name="departmentCode" /></mat-form-field>
        <button mat-flat-button type="submit"><mat-icon>search</mat-icon>Filtrer</button>
        <button mat-button type="button" (click)="reset()">Effacer</button>
      </form>
      <div class="card" style="padding:0">
        @for (e of page()?.content ?? []; track e.id) {
          <div class="entry">
            <button type="button" class="head" (click)="open.set(open() === e.id ? null : e.id)">
              <span class="when muted small">{{ e.occurredAt | date: 'medium' }}</span>
              <strong>{{ e.eventType }}</strong>
              <span class="muted small">{{ e.subjectType }} {{ e.subjectId?.slice(0, 8) }}@if (e.departmentCode) { · {{ e.departmentCode }} }</span>
              <span class="spacer"></span>
              <span class="muted small">{{ e.actorId ? 'par ' + e.actorId.slice(0, 8) : 'système' }}</span>
              <mat-icon>{{ open() === e.id ? 'expand_less' : 'expand_more' }}</mat-icon>
            </button>
            @if (open() === e.id) {
              <div class="details small">
                <div>Événement {{ e.eventId }} · source {{ e.sourceTopic }} · requête {{ e.correlationId ?? '—' }}</div>
                <div>Auteur : {{ e.actorId ?? 'système' }} · objet : {{ e.subjectId ?? '—' }}</div>
                <pre>{{ e.details | json }}</pre>
              </div>
            }
          </div>
        } @empty {
          <div class="empty">Aucun événement.</div>
        }
        <mat-paginator [length]="page()?.totalElements ?? 0" [pageIndex]="query.page" [pageSize]="query.size" [pageSizeOptions]="[50, 100, 200]" (page)="paginate($event)" />
      </div>
    </div>
  `,
  styles: `
    .entry { border-bottom: 1px solid var(--mat-sys-outline-variant); }
    .head { display: flex; align-items: center; gap: 12px; width: 100%; padding: 10px 16px; border: 0; background: none; cursor: pointer; font: inherit; color: inherit; text-align: left; flex-wrap: wrap; }
    .head:hover { background: var(--mat-sys-surface-container); }
    .when { width: 170px; }
    .details { padding: 0 16px 12px; }
    pre { background: var(--mat-sys-surface-container); padding: 8px; border-radius: 8px; overflow-x: auto; }
  `,
})
export class AuditPage {
  private readonly api = inject(AuditApi);
  private readonly toast = inject(Toast);
  protected readonly page = signal<Page<AuditEntry> | null>(null);
  protected readonly open = signal<string | null>(null);
  protected query: AuditQuery = { eventType: '', actorId: '', subjectId: '', departmentCode: '', page: 0, size: 50 };

  constructor() {
    this.load();
  }

  protected search(): void {
    this.query.page = 0;
    this.load();
  }

  protected reset(): void {
    this.query = { eventType: '', actorId: '', subjectId: '', departmentCode: '', page: 0, size: 50 };
    this.load();
  }

  protected paginate(e: PageEvent): void {
    this.query.page = e.pageIndex;
    this.query.size = e.pageSize;
    this.load();
  }

  private load(): void {
    const q = Object.fromEntries(Object.entries(this.query).map(([k, v]) => [k, typeof v === 'string' ? v.trim() : v]));
    this.api.search(q).subscribe({ next: (p) => this.page.set(p), error: (e) => this.toast.error(e) });
  }
}
