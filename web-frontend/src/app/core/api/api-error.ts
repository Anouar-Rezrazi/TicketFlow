import { HttpErrorResponse } from '@angular/common/http';
import { ProblemDetail } from './models';

export type ApiErrorKind =
  | 'offline'
  | 'unavailable'
  | 'unauthorized'
  | 'forbidden'
  | 'not-found'
  | 'conflict'
  | 'expired'
  | 'invalid'
  | 'unknown';

/** A failed API call, translated into something a person can act on. */
export interface ApiError {
  kind: ApiErrorKind;
  status: number;
  title: string;
  message: string;
}

/** Spring's default detail for a bean-validation failure; it says nothing useful to a user. */
const SPRING_VALIDATION_DETAIL = 'Invalid request content.';

function problemOf(body: unknown): ProblemDetail | null {
  if (body && typeof body === 'object' && ('detail' in body || 'title' in body)) {
    return body as ProblemDetail;
  }
  return null;
}

export function toApiError(error: unknown): ApiError {
  if (!(error instanceof HttpErrorResponse)) {
    return {
      kind: 'unknown',
      status: 0,
      title: 'Something went wrong',
      message: error instanceof Error ? error.message : 'An unexpected error occurred.',
    };
  }

  const problem = problemOf(error.error);
  const detail = problem?.detail?.trim() || null;
  const status = error.status;

  if (status === 0) {
    return {
      kind: 'offline',
      status,
      title: 'Cannot reach TicketFlow',
      message: 'The API gateway did not answer. Check your connection, or that the gateway is running, then try again.',
    };
  }
  if (status === 401) {
    return {
      kind: 'unauthorized',
      status,
      title: 'Please sign in',
      message: 'You are not signed in, or your session has ended. Sign in and try again.',
    };
  }
  if (status === 403) {
    return {
      kind: 'forbidden',
      status,
      title: 'Not allowed',
      message: 'Your account does not have access to this action.',
    };
  }
  if (status === 404) {
    return { kind: 'not-found', status, title: 'Not found', message: detail ?? 'This item does not exist or was removed.' };
  }
  if (status === 409) {
    return { kind: 'conflict', status, title: 'Not possible right now', message: detail ?? 'The request conflicts with the current state.' };
  }
  if (status === 410) {
    return { kind: 'expired', status, title: 'No longer available', message: detail ?? 'This item has expired.' };
  }
  if (status === 400 || status === 422) {
    return {
      kind: 'invalid',
      status,
      title: 'Check the form',
      message:
        detail && detail !== SPRING_VALIDATION_DETAIL
          ? detail
          : 'Some values were rejected by the server. Correct the highlighted fields and try again.',
    };
  }
  // 502/503/504 come from the gateway (no instance registered, timeout) or from a service whose
  // circuit breaker is open. A 5xx without a problem body is usually a proxy that lost the gateway.
  if (status === 502 || status === 503 || status === 504 || (status >= 500 && !problem)) {
    return {
      kind: 'unavailable',
      status,
      title: 'Service temporarily unavailable',
      message: detail ?? 'A TicketFlow service is not responding right now. Your data is safe; try again in a moment.',
    };
  }
  return {
    kind: 'unknown',
    status,
    title: 'Something went wrong',
    message: detail ?? `The server answered with an unexpected error (HTTP ${status}).`,
  };
}
