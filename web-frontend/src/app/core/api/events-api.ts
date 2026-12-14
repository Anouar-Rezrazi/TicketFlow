import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { APP_CONFIG } from './api-config';
import { EventRequest, EventResponse } from './models';

/** event-service, routed by the gateway under /api/events. */
@Injectable({ providedIn: 'root' })
export class EventsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${inject(APP_CONFIG).apiBase}/events`;

  /** Public catalogue: PUBLISHED events only, soonest first. */
  listPublished(venue?: string | null) {
    let params = new HttpParams();
    if (venue?.trim()) {
      params = params.set('venue', venue.trim());
    }
    return this.http.get<EventResponse[]>(this.base, { params });
  }

  get(id: number) {
    return this.http.get<EventResponse>(`${this.base}/${id}`);
  }

  create(request: EventRequest) {
    return this.http.post<EventResponse>(this.base, request);
  }

  update(id: number, request: EventRequest) {
    return this.http.put<EventResponse>(`${this.base}/${id}`, request);
  }

  publish(id: number) {
    return this.http.post<EventResponse>(`${this.base}/${id}/publish`, null);
  }

  close(id: number) {
    return this.http.post<EventResponse>(`${this.base}/${id}/close`, null);
  }
}
