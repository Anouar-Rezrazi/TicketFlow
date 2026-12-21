import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { APP_CONFIG } from '../api/api-config';
import { Auth } from './auth';

/**
 * Adds `Authorization: Bearer <access token>` to calls to the TicketFlow API, and only to them
 * (the token must never leak to another origin). Public calls go out without a token when the
 * visitor is signed out. A 401 means the token is no longer accepted: sign out locally.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const apiBase = inject(APP_CONFIG).apiBase;
  if (!isApiCall(req.url, apiBase)) {
    return next(req);
  }
  const auth = inject(Auth);
  return from(auth.accessToken()).pipe(
    switchMap((token) => next(token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req)),
    catchError((err: unknown) => {
      if (err instanceof HttpErrorResponse && err.status === 401) {
        auth.clear();
      }
      return throwError(() => err);
    }),
  );
};

function isApiCall(url: string, apiBase: string): boolean {
  return url === apiBase || url.startsWith(`${apiBase}/`) || url.startsWith(`${apiBase}?`);
}
