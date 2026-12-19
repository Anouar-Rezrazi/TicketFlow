import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { APP_CONFIG } from './api-config';
import { BookedSeatsResponse, BookingRequest, BookingResponse, Page } from './models';

/** booking-service, routed by the gateway under /api/v1/bookings. */
@Injectable({ providedIn: 'root' })
export class BookingsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${inject(APP_CONFIG).apiBase}/bookings`;

  create(request: BookingRequest) {
    return this.http.post<BookingResponse>(this.base, request);
  }

  get(id: number) {
    return this.http.get<BookingResponse>(`${this.base}/${id}`);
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
