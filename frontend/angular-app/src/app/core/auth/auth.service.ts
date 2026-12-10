import { HttpClient, HttpContext, HttpContextToken } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { TokenResponse } from '../models';

/** Requests flagged with this are sent without the access token and never retried on 401. */
export const SKIP_AUTH = new HttpContextToken<boolean>(() => false);
export const PUBLIC_REQUEST = new HttpContext().set(SKIP_AUTH, true);

const STORAGE_KEY = 'schoolplat.session';
const LOCK_NAME = 'schoolplat.refresh';
/** Refresh this long before the access token expires (clock skew, slow networks). */
const EXPIRY_MARGIN_MS = 30_000;

interface StoredSession {
  accessToken: string;
  accessTokenExpiresAt: number;
  refreshToken: string;
}

/** Claims of the access token (identity-service AccessTokenIssuer). Display and UI only: every service checks again. */
export interface Claims {
  sub: string;
  email: string;
  roles: string[];
  perms: string[];
  scopes: { department?: string[] };
  exp: number;
}

export function decodeClaims(token: string): Claims {
  const part = token.split('.')[1] ?? '';
  const json = atob(part.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(part.length / 4) * 4, '='));
  const bytes = Uint8Array.from(json, (c) => c.charCodeAt(0));
  const claims = JSON.parse(new TextDecoder().decode(bytes)) as Partial<Claims>;
  return {
    sub: claims.sub ?? '',
    email: claims.email ?? '',
    roles: claims.roles ?? [],
    perms: claims.perms ?? [],
    scopes: claims.scopes ?? {},
    exp: claims.exp ?? 0,
  };
}

/**
 * Sign-in state. The refresh token is kept in localStorage so a reload or a new tab stays signed
 * in; refresh tokens rotate and a reused one revokes the session (identity-service), so refreshes
 * are serialized across tabs with the Web Locks API and a tab adopts a pair another tab obtained.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly session = signal<StoredSession | null>(readStored());
  private refreshing: Promise<string | null> | null = null;

  readonly claims = computed(() => {
    const s = this.session();
    return s ? decodeClaims(s.accessToken) : null;
  });
  readonly signedIn = computed(() => this.session() !== null);
  readonly userId = computed(() => this.claims()?.sub ?? null);
  readonly email = computed(() => this.claims()?.email ?? '');
  readonly roles = computed(() => this.claims()?.roles ?? []);
  readonly permissions = computed(() => new Set(this.claims()?.perms ?? []));
  readonly departments = computed(() => this.claims()?.scopes.department ?? []);

  constructor() {
    // Another tab signed in, refreshed or signed out.
    window.addEventListener('storage', (e) => {
      if (e.key === STORAGE_KEY) {
        this.session.set(readStored());
      }
    });
  }

  has(permission: string): boolean {
    return this.permissions().has(permission);
  }

  hasAny(...permissions: string[]): boolean {
    const held = this.permissions();
    return permissions.some((p) => held.has(p));
  }

  async login(email: string, password: string): Promise<void> {
    const tokens = await firstValueFrom(
      this.http.post<TokenResponse>('/api/v1/auth/login', { email, password }, { context: PUBLIC_REQUEST }),
    );
    this.store(tokens);
  }

  /** A valid access token, refreshed first if it is about to expire; null when signed out. */
  async accessToken(): Promise<string | null> {
    const s = this.session();
    if (!s) {
      return null;
    }
    if (s.accessTokenExpiresAt - EXPIRY_MARGIN_MS > Date.now()) {
      return s.accessToken;
    }
    return this.refresh(s.refreshToken);
  }

  /** Get a new pair (after a 401 too). Concurrent callers share one refresh. */
  refresh(staleRefreshToken = this.session()?.refreshToken): Promise<string | null> {
    if (!staleRefreshToken) {
      return Promise.resolve(null);
    }
    if (!this.refreshing) {
      this.refreshing = this.withLock(() => this.doRefresh(staleRefreshToken)).finally(() => {
        this.refreshing = null;
      });
    }
    return this.refreshing;
  }

  async logout(): Promise<void> {
    const s = this.session();
    this.clear();
    if (s) {
      try {
        await firstValueFrom(
          this.http.post('/api/v1/auth/logout', { refreshToken: s.refreshToken }, { context: PUBLIC_REQUEST }),
        );
      } catch {
        // Already signed out or offline: the local session is gone anyway.
      }
    }
    await this.router.navigate(['/login']);
  }

  /** The session is over (refresh refused): back to the sign-in page, then here again. */
  expire(): void {
    this.clear();
    const returnUrl = this.router.url.startsWith('/login') ? undefined : this.router.url;
    void this.router.navigate(['/login'], { queryParams: returnUrl ? { returnUrl } : {} });
  }

  clear(): void {
    localStorage.removeItem(STORAGE_KEY);
    this.session.set(null);
  }

  private async doRefresh(staleRefreshToken: string): Promise<string | null> {
    // Another tab may have refreshed while we waited for the lock.
    const current = readStored();
    if (!current) {
      this.session.set(null);
      return null;
    }
    if (current.refreshToken !== staleRefreshToken && current.accessTokenExpiresAt - EXPIRY_MARGIN_MS > Date.now()) {
      this.session.set(current);
      return current.accessToken;
    }
    try {
      const tokens = await firstValueFrom(
        this.http.post<TokenResponse>(
          '/api/v1/auth/refresh',
          { refreshToken: current.refreshToken },
          { context: PUBLIC_REQUEST },
        ),
      );
      this.store(tokens);
      return tokens.accessToken;
    } catch {
      this.clear();
      return null;
    }
  }

  private withLock<T>(work: () => Promise<T>): Promise<T> {
    const locks = (navigator as Navigator & { locks?: LockManager }).locks;
    // request() resolves with the callback's own result (the TypeScript typing nests the promise).
    return locks ? (locks.request(LOCK_NAME, work) as unknown as Promise<T>) : work();
  }

  private store(tokens: TokenResponse): void {
    const s: StoredSession = {
      accessToken: tokens.accessToken,
      accessTokenExpiresAt: Date.parse(tokens.accessTokenExpiresAt) || Date.now() + tokens.expiresIn * 1000,
      refreshToken: tokens.refreshToken,
    };
    localStorage.setItem(STORAGE_KEY, JSON.stringify(s));
    this.session.set(s);
  }
}

function readStored(): StoredSession | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    const s = raw ? (JSON.parse(raw) as StoredSession) : null;
    return s?.accessToken && s.refreshToken ? s : null;
  } catch {
    return null;
  }
}
