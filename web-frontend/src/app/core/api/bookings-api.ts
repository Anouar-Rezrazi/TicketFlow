import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { APP_CONFIG } from './api-config';
import { BookingRequest, BookingResponse } from './models';

/** booking-service, routed by the gateway under /api/bookings. */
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

  listByCustomer(customerId: number) {
    return this.http.get<BookingResponse[]>(this.base, {
      params: new HttpParams().set('customerId', customerId),
    });
  }

  listByEvent(eventId: number) {
    return this.http.get<BookingResponse[]>(this.base, {
      params: new HttpParams().set('eventId', eventId),
    });
  }
}
