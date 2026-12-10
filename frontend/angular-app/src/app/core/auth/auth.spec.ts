import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { authInterceptor } from './auth.interceptor';
import { AuthService, decodeClaims } from './auth.service';
import { permissionGuard } from './guards';

/** An unsigned JWT with these claims (the browser never verifies signatures). */
function jwt(claims: object): string {
  const b64 = (o: object) =>
    btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(o))))
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '');
  return `${b64({ alg: 'none' })}.${b64(claims)}.sig`;
}

function tokens(perms: string[], expiresInMs = 600_000, refreshToken = 'refresh-1') {
  return {
    tokenType: 'Bearer',
    accessToken: jwt({ sub: 'u-1', email: 'élève@univ.local', roles: ['Étudiant'], perms, scopes: { department: ['info'] } }),
    expiresIn: expiresInMs / 1000,
    accessTokenExpiresAt: new Date(Date.now() + expiresInMs).toISOString(),
    refreshToken,
    refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
  };
}

describe('decodeClaims', () => {
  it('reads permissions, scopes and non-ASCII text', () => {
    const c = decodeClaims(tokens(['request:create']).accessToken);
    expect(c.sub).toBe('u-1');
    expect(c.email).toBe('élève@univ.local');
    expect(c.roles).toEqual(['Étudiant']);
    expect(c.perms).toEqual(['request:create']);
    expect(c.scopes.department).toEqual(['info']);
  });
});

describe('AuthService and interceptor', () => {
  let http: HttpTestingController;
  let auth: AuthService;
  let client: HttpClient;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    client = TestBed.inject(HttpClient);
  });

  afterEach(() => http.verify());

  async function signIn(perms: string[], expiresInMs?: number): Promise<void> {
    const done = auth.login('a@univ.local', 'secret-password');
    const req = http.expectOne('/api/v1/auth/login');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush(tokens(perms, expiresInMs));
    await done;
  }

  /** Let the interceptor's promise chain reach the HTTP backend. */
  const tick = () => new Promise((r) => setTimeout(r));

  it('stores the session and exposes permissions', async () => {
    await signIn(['request:create', 'assistant:use']);
    expect(auth.signedIn()).toBe(true);
    expect(auth.has('request:create')).toBe(true);
    expect(auth.hasAny('user:read:all', 'assistant:use')).toBe(true);
    expect(auth.departments()).toEqual(['info']);
    expect(localStorage.getItem('schoolplat.session')).toContain('refresh-1');
  });

  it('adds the bearer token to API calls only', async () => {
    await signIn(['x']);
    const result = firstValueFrom(client.get('/api/v1/requests'));
    await tick();
    const req = http.expectOne('/api/v1/requests');
    expect(req.request.headers.get('Authorization')).toMatch(/^Bearer /);
    req.flush({ ok: true });
    await result;

    const asset = firstValueFrom(client.get('/assets/x.json'));
    await tick();
    const other = http.expectOne('/assets/x.json');
    expect(other.request.headers.has('Authorization')).toBe(false);
    other.flush({});
    await asset;
  });

  it('refreshes once on 401 and replays the call', async () => {
    await signIn(['x']);
    const result = firstValueFrom(client.get<{ ok: boolean }>('/api/v1/notifications'));
    await tick();
    http.expectOne('/api/v1/notifications').flush({}, { status: 401, statusText: 'Unauthorized' });
    await tick();
    const refresh = http.expectOne('/api/v1/auth/refresh');
    expect(refresh.request.body).toEqual({ refreshToken: 'refresh-1' });
    refresh.flush(tokens(['x'], 600_000, 'refresh-2'));
    await tick();
    http.expectOne('/api/v1/notifications').flush({ ok: true });
    expect(await result).toEqual({ ok: true });
    expect(localStorage.getItem('schoolplat.session')).toContain('refresh-2');
  });

  it('refreshes before the call when the access token is about to expire', async () => {
    await signIn(['x'], 5_000); // inside the 30 s margin
    const result = firstValueFrom(client.get('/api/v1/users/me'));
    await tick();
    http.expectOne('/api/v1/auth/refresh').flush(tokens(['x'], 600_000, 'refresh-2'));
    await tick();
    http.expectOne('/api/v1/users/me').flush({});
    await result;
  });

  it('signs out when the refresh is refused', async () => {
    await signIn(['x']);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const result = firstValueFrom(client.get('/api/v1/requests')).catch((e) => e);
    await tick();
    http.expectOne('/api/v1/requests').flush({}, { status: 401, statusText: 'Unauthorized' });
    await tick();
    http.expectOne('/api/v1/auth/refresh').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect((await result).status).toBe(401);
    expect(auth.signedIn()).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/login'], expect.anything());
  });

  it('permissionGuard leaves signed-out visitors to the sign-in guard', () => {
    const r = TestBed.runInInjectionContext(() => permissionGuard({ data: { anyOf: ['user:read:all'] } } as never, []));
    expect(r).toBe(true);
  });

  it('permissionGuard lets through with any listed permission', async () => {
    await signIn(['document:read:public']);
    const run = (anyOf: string[]) =>
      TestBed.runInInjectionContext(() => permissionGuard({ data: { anyOf } } as never, []));
    expect(run(['document:read:public', 'document:read:restricted'])).toBe(true);
    expect(run(['user:read:all'])).not.toBe(true); // a UrlTree to /forbidden
    expect(run([])).toBe(true);
  });
});
