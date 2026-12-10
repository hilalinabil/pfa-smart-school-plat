import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';

import { NotificationsApi, RequestsApi, UsersApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { AppNotification, RequestSummary, User } from '../../core/models';
import { StatusChip } from '../../shared/status-chip';

interface Shortcut {
  label: string;
  hint: string;
  icon: string;
  link: string;
  anyOf: string[];
}

const SHORTCUTS: Shortcut[] = [
  { label: "Poser une question", hint: "L'assistant répond à partir des documents de l'université", icon: 'smart_toy', link: '/assistant', anyOf: ['assistant:use'] },
  { label: 'Nouvelle demande', hint: 'Attestation, relevé de notes, réclamation…', icon: 'add_task', link: '/requests/new', anyOf: ['request:create'] },
  { label: 'Documents', hint: 'Règlements, calendriers, guides', icon: 'description', link: '/documents', anyOf: ['document:read:public', 'document:read:restricted'] },
  { label: 'Demandes à traiter', hint: 'File des demandes de votre service', icon: 'inbox', link: '/requests', anyOf: ['request:read:assigned', 'request:read:department', 'request:read:all'] },
  { label: 'Administration', hint: 'Utilisateurs, rôles, statistiques', icon: 'dashboard', link: '/admin', anyOf: ['user:read:all'] },
];

@Component({
  selector: 'app-home',
  imports: [RouterLink, DatePipe, MatIconModule, MatButtonModule, StatusChip],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class HomePage {
  protected readonly auth = inject(AuthService);
  private readonly users = inject(UsersApi);
  private readonly requestsApi = inject(RequestsApi);
  private readonly notificationsApi = inject(NotificationsApi);

  protected readonly profile = signal<User | null>(null);
  protected readonly requests = signal<RequestSummary[]>([]);
  protected readonly notifications = signal<AppNotification[]>([]);
  protected readonly shortcuts = computed(() => SHORTCUTS.filter((s) => this.auth.hasAny(...s.anyOf)));
  protected readonly greeting = computed(() => {
    const p = this.profile();
    return p ? `Bonjour ${p.firstName}` : 'Bonjour';
  });
  protected readonly staff = computed(() =>
    this.auth.hasAny('request:read:assigned', 'request:read:department', 'request:read:all'),
  );

  constructor() {
    const canReadRequests = this.auth.hasAny('request:read:own', 'request:read:assigned', 'request:read:department', 'request:read:all');
    forkJoin({
      profile: this.auth.has('user:read:own') ? this.users.me().pipe(catchError(() => of(null))) : of(null),
      requests: canReadRequests
        ? this.requestsApi
            .list({ view: this.auth.has('request:create') ? 'MINE' : 'ALL', size: 5 })
            .pipe(catchError(() => of(null)))
        : of(null),
      notifications: this.notificationsApi.list(false, 0, 5).pipe(catchError(() => of(null))),
    }).subscribe(({ profile, requests, notifications }) => {
      this.profile.set(profile);
      this.requests.set(requests?.content ?? []);
      this.notifications.set(notifications?.content ?? []);
    });
  }
}
