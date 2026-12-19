import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { EMPTY, expand, reduce } from 'rxjs';
import { APP_CONFIG } from './api-config';
import { EventRequest, EventResponse, Page } from './models';

export interface EventSearch {
  q?: string;
  venue?: string;
  page?: number;
  size?: number;
}

/** event-service, routed by the gateway under /api/v1/events. */
@Injectable({ providedIn: 'root' })
export class EventsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${inject(APP_CONFIG).apiBase}/events`;

  /** Public catalogue: one page of PUBLISHED events, soonest first. The server caps size at 100. */
  search({ q, venue, page = 0, size = 20 }: EventSearch = {}) {
    let params = new HttpParams().set('page', page).set('size', size);
    if (q?.trim()) {
      params = params.set('q', q.trim());
    }
    if (venue?.trim()) {
      params = params.set('venue', venue.trim());
    }
    return this.http.get<Page<EventResponse>>(this.base, { params });
  }

  /** Every PUBLISHED event, fetched page by page (back-office list and its counters). */
  listAllPublished() {
    const size = 100;
    return this.search({ size }).pipe(
      expand((p) => (p.page + 1 < p.totalPages ? this.search({ page: p.page + 1, size }) : EMPTY)),
      reduce((all, p) => [...all, ...p.content], [] as EventResponse[]),
    );
  }

  /** Venues that have published events. */
  venues() {
    return this.http.get<string[]>(`${this.base}/venues`);
  }

  /** Public detail: drafts answer 404. */
  get(id: number) {
    return this.http.get<EventResponse>(`${this.base}/${id}`);
  }

  /** Back-office read: any status, drafts included. */
  getForManagement(id: number) {
    return this.http.get<EventResponse>(`${this.base}/admin/${id}`);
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
