import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { APP_CONFIG } from './api-config';
import { BookedSeatsResponse, BookingRequest, BookingResponse, Page } from './models';

export const IDEMPOTENCY_HEADER = 'Idempotency-Key';

/** A fresh key for one booking attempt. */
export function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) {
    return crypto.randomUUID();
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
}

/** booking-service, routed by the gateway under /api/v1/bookings. */
@Injectable({ providedIn: 'root' })
export class BookingsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${inject(APP_CONFIG).apiBase}/bookings`;

  /**
   * Holds seats. Pass the same idempotencyKey when retrying the same attempt: booking-service then
   * returns the booking it already created instead of creating a second one.
   */
  create(request: BookingRequest, idempotencyKey?: string) {
    const headers: Record<string, string> = idempotencyKey ? { [IDEMPOTENCY_HEADER]: idempotencyKey } : {};
    return this.http.post<BookingResponse>(this.base, request, { headers });
  }

  get(id: number) {
    return this.http.get<BookingResponse>(`${this.base}/${id}`);
  }

  /** PENDING -> CONFIRMED. Stands in for a successful payment until payment-service exists. 410 if the hold expired. */
  confirm(id: number) {
    return this.http.post<BookingResponse>(`${this.base}/${id}/confirm`, null);
  }

  /** Cancels a PENDING or CONFIRMED booking; its seats go back on sale. */
  cancel(id: number) {
    return this.http.post<BookingResponse>(`${this.base}/${id}/cancel`, null);
  }

  /** One page of the customer's bookings, newest first. */
  listByCustomer(customerId: number, page = 0, size = 20) {
    return this.http.get<Page<BookingResponse>>(this.base, {
      params: new HttpParams().set('customerId', customerId).set('page', page).set('size', size),
    });
  }

  bookedSeats(eventId: number) {
    return this.http.get<BookedSeatsResponse>(`${this.base}/booked-seats`, {
      params: new HttpParams().set('eventId', eventId),
    });
  }
}
