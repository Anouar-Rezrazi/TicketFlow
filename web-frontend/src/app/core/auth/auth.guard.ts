import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Auth, Role } from './auth';

/**
 * Route guards. They only make the app pleasant (no page that is bound to fail):
 * the real access control is done by the gateway and the services on every API call.
 */

/** Signed-in users only; others are sent to the Keycloak login, then back here. */
export const requireLogin: CanActivateFn = (_route, state) => {
  const auth = inject(Auth);
  if (auth.isLoggedIn()) {
    return true;
  }
  void auth.login(state.url);
  return false;
};

/** Signed-in users with at least one of these roles; others see the "not allowed" page. */
export function requireRole(...roles: Role[]): CanActivateFn {
  return (_route, state) => {
    const auth = inject(Auth);
    if (!auth.isLoggedIn()) {
      void auth.login(state.url);
      return false;
    }
    return auth.hasAnyRole(...roles) || inject(Router).createUrlTree(['/forbidden']);
  };
}
