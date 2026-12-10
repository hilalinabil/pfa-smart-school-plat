import { inject } from '@angular/core';
import { CanActivateFn, CanMatchFn, Router } from '@angular/router';

import { AuthService } from './auth.service';

/** Signed-in users only; others go to the sign-in page and come back after. */
export const signedInGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthService);
  return auth.signedIn() || inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
};

/** Sign-in, activation and reset pages: a signed-in user goes home. */
export const signedOutGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return !auth.signedIn() || inject(Router).createUrlTree(['/']);
};

/**
 * Route data `anyOf: string[]`: the user needs at least one of these permissions. Only hides
 * screens; every service enforces its own rules.
 */
export const permissionGuard: CanMatchFn = (route) => {
  const auth = inject(AuthService);
  // canMatch runs before the shell's signedInGuard: let a signed-out visitor through so that
  // guard sends them to the sign-in page with the right returnUrl.
  if (!auth.signedIn()) {
    return true;
  }
  const anyOf = (route.data?.['anyOf'] as string[] | undefined) ?? [];
  return anyOf.length === 0 || auth.hasAny(...anyOf) || inject(Router).createUrlTree(['/forbidden']);
};
