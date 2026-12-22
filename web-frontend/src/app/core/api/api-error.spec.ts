import { HttpErrorResponse } from '@angular/common/http';
import { toApiError } from './api-error';

function httpError(status: number, error: unknown = null) {
  return new HttpErrorResponse({ status, error, url: '/api/test' });
}

describe('toApiError', () => {
  it('asks to sign in on a 401 and explains a 403', () => {
    expect(toApiError(httpError(401)).kind).toBe('unauthorized');
    expect(toApiError(httpError(403)).kind).toBe('forbidden');
  });

  it('reports an expired hold (410) with its detail', () => {
    const err = toApiError(httpError(410, { status: 410, detail: 'Booking 3 has expired; its seats were released. Please book again.' }));
    expect(err.kind).toBe('expired');
    expect(err.message).toBe('Booking 3 has expired; its seats were released. Please book again.');
  });

  it('reports an unreachable gateway as offline', () => {
    expect(toApiError(httpError(0)).kind).toBe('offline');
  });

  it('keeps the ProblemDetail detail of a 409', () => {
    const err = toApiError(httpError(409, { status: 409, detail: 'Only a DRAFT event can be published, but it is CLOSED' }));
    expect(err.kind).toBe('conflict');
    expect(err.message).toBe('Only a DRAFT event can be published, but it is CLOSED');
  });

  it('maps a booking-service 503 (circuit open) to unavailable with its detail', () => {
    const err = toApiError(httpError(503, { status: 503, detail: 'Event service is temporarily unavailable' }));
    expect(err.kind).toBe('unavailable');
    expect(err.message).toBe('Event service is temporarily unavailable');
  });

  it('treats a 5xx without a problem body as an unavailable dependency', () => {
    expect(toApiError(httpError(500, 'Error occurred while trying to proxy')).kind).toBe('unavailable');
  });

  it('replaces Spring\'s generic validation detail with an actionable message', () => {
    const err = toApiError(httpError(400, { status: 400, detail: 'Invalid request content.' }));
    expect(err.kind).toBe('invalid');
    expect(err.message).not.toContain('Invalid request content');
  });

  it('handles 404 and non-HTTP errors', () => {
    expect(toApiError(httpError(404)).kind).toBe('not-found');
    expect(toApiError(new Error('boom'))).toMatchObject({ kind: 'unknown', message: 'boom' });
  });
});
