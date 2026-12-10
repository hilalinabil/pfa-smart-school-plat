import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';

import { AuthService, SKIP_AUTH } from './auth.service';

/**
 * Adds the access token to API calls. On a 401, refreshes once and replays the call; if the
 * refresh is refused, the session is over (sign-in page).
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.context.get(SKIP_AUTH) || !req.url.startsWith('/api/')) {
    return next(req);
  }
  const auth = inject(AuthService);
  const withToken = (token: string | null): HttpRequest<unknown> =>
    token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;

  return from(auth.accessToken()).pipe(
    switchMap((token) =>
      next(withToken(token)).pipe(
        catchError((err: unknown) => {
          if (!(err instanceof HttpErrorResponse) || err.status !== 401 || !token) {
            return throwError(() => err);
          }
          return from(auth.refresh()).pipe(
            switchMap((fresh) => {
              if (!fresh) {
                auth.expire();
                return throwError(() => err);
              }
              return next(withToken(fresh));
            }),
          );
        }),
      ),
    ),
  );
};
