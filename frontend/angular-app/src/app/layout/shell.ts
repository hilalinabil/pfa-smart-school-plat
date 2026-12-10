import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatBadgeModule } from '@angular/material/badge';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { MatMenuModule } from '@angular/material/menu';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';

import { AuthService } from '../core/auth/auth.service';
import { ADMIN_NAV, MAIN_NAV, NavItem } from './nav';
import { UnreadCount } from './unread.service';

@Component({
  selector: 'app-shell',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatSidenavModule,
    MatToolbarModule,
    MatListModule,
    MatIconModule,
    MatButtonModule,
    MatBadgeModule,
    MatMenuModule,
    MatDividerModule,
    MatTooltipModule,
  ],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell implements OnInit, OnDestroy {
  protected readonly auth = inject(AuthService);
  protected readonly unread = inject(UnreadCount);
  private readonly router = inject(Router);

  protected readonly handset = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 900px)')
      .pipe(map((r) => r.matches)),
    { initialValue: false },
  );
  protected readonly opened = signal(true);

  protected readonly mainNav = computed(() => this.visible(MAIN_NAV));
  protected readonly adminNav = computed(() => this.visible(ADMIN_NAV));
  protected readonly initials = computed(() => (this.auth.email()[0] ?? '?').toUpperCase());

  constructor() {
    this.router.events.pipe(filter((e) => e instanceof NavigationEnd)).subscribe(() => {
      if (this.handset()) {
        this.opened.set(false);
      }
      this.unread.refresh();
    });
  }

  ngOnInit(): void {
    this.unread.start();
  }

  ngOnDestroy(): void {
    this.unread.stop();
  }

  protected toggle(): void {
    this.opened.update((o) => !o);
  }

  protected logout(): void {
    void this.auth.logout();
  }

  private visible(items: NavItem[]): NavItem[] {
    this.auth.permissions(); // track changes of the token
    return items.filter((i) => i.anyOf.length === 0 || this.auth.hasAny(...i.anyOf));
  }
}
