import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, map, Observable, of, Subscription, throwError } from 'rxjs';
import { ApiError, toApiError } from '../../core/api/api-error';
import { EventsApi } from '../../core/api/events-api';
import { EventResponse, EventStatus } from '../../core/api/models';
import { ManagedEvents } from '../../core/session/managed-events';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { PricePipe } from '../../shared/price.pipe';
import { StatusBadge } from '../../shared/status-badge';

type StatusFilter = 'ALL' | EventStatus;

/** RF-03 back-office: list events and move them through DRAFT -> PUBLISHED -> CLOSED. */
@Component({
  selector: 'tf-admin-events',
  imports: [RouterLink, DatePipe, PricePipe, Loading, ErrorPanel, StatusBadge],
  templateUrl: './admin-events.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminEvents {
  private readonly api = inject(EventsApi);
  private readonly managed = inject(ManagedEvents);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;

  protected readonly events = signal<EventResponse[]>([]);

  /** A published event whose start has passed can no longer be booked: shown as "Ended". */
  protected hasStarted(e: EventResponse): boolean {
    return new Date(e.startsAt).getTime() <= Date.now();
  }
  protected readonly loading = signal(true);
  protected readonly error = signal<ApiError | null>(null);

  protected readonly filter = signal<StatusFilter>('ALL');
  protected readonly filters: { value: StatusFilter; label: string }[] = [
    { value: 'ALL', label: 'All' },
    { value: 'DRAFT', label: 'Drafts' },
    { value: 'PUBLISHED', label: 'On sale' },
    { value: 'CLOSED', label: 'Closed' },
  ];
  protected readonly counts = computed(() => {
    const counts: Record<StatusFilter, number> = { ALL: 0, DRAFT: 0, PUBLISHED: 0, CLOSED: 0 };
    for (const e of this.events()) {
      counts.ALL++;
      counts[e.status]++;
    }
    return counts;
  });
  protected readonly visible = computed(() => {
    const f = this.filter();
    return this.events()
      .filter((e) => f === 'ALL' || e.status === f)
      .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  });

  protected readonly busyId = signal<number | null>(null);
  protected readonly actionError = signal<{ id: number; error: ApiError } | null>(null);

  protected readonly lookupId = signal('');
  protected readonly lookupError = signal<string | null>(null);
  protected readonly lookingUp = signal(false);

  constructor() {
    this.load();
  }

  /**
   * Published events come from the public listing; drafts and closed events are fetched
   * one by one from the ids remembered on this browser (no admin listing endpoint yet).
   */
  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(null);

    const ids = this.managed.ids();
    const remembered: Observable<(EventResponse | null)[]> = ids.length
      ? forkJoin(ids.map((id) => this.api.getForManagement(id).pipe(catchError((err: unknown) => this.skipMissing(id, err)))))
      : of([]);

    this.request = forkJoin([this.api.listAllPublished(), remembered])
      .pipe(
        map(([published, others]) => mergeById([...published, ...others.filter((e): e is EventResponse => e !== null)])),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (events) => {
          this.events.set(events);
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.error.set(toApiError(err));
          this.loading.set(false);
        },
      });
  }

  /** An id that no longer exists is forgotten; any other failure fails the whole load. */
  private skipMissing(id: number, err: unknown): Observable<null> {
    if (toApiError(err).kind === 'not-found') {
      this.managed.remove(id);
      return of(null);
    }
    return throwError(() => err);
  }

  protected setFilter(value: StatusFilter): void {
    this.filter.set(value);
  }

  protected publish(event: EventResponse): void {
    this.transition(event, this.api.publish(event.id));
  }

  protected close(event: EventResponse): void {
    const ok = confirm(`Close bookings for "${event.title}"? A closed event cannot be reopened or edited.`);
    if (ok) {
      this.transition(event, this.api.close(event.id));
    }
  }

  private transition(event: EventResponse, call: Observable<EventResponse>): void {
    this.busyId.set(event.id);
    this.actionError.set(null);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (updated) => {
        this.managed.add(updated.id);
        this.replace(updated);
        this.busyId.set(null);
      },
      error: (err: unknown) => {
        this.actionError.set({ id: event.id, error: toApiError(err) });
        this.busyId.set(null);
      },
    });
  }

  protected onLookupInput(event: Event): void {
    this.lookupId.set((event.target as HTMLInputElement).value);
    this.lookupError.set(null);
  }

  protected openById(): void {
    const id = Number(this.lookupId().trim().replace(/^#/, ''));
    if (!Number.isInteger(id) || id < 1) {
      this.lookupError.set('Enter an event number, for example 7.');
      return;
    }
    this.lookingUp.set(true);
    this.api
      .getForManagement(id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (event) => {
          this.managed.add(event.id);
          this.replace(event);
          this.filter.set('ALL');
          this.lookupId.set('');
          this.lookingUp.set(false);
        },
        error: (err: unknown) => {
          const apiError = toApiError(err);
          this.lookupError.set(apiError.kind === 'not-found' ? `No event has the number ${id}.` : apiError.message);
          this.lookingUp.set(false);
        },
      });
  }

  private replace(updated: EventResponse): void {
    this.events.update((list) => mergeById([...list.filter((e) => e.id !== updated.id), updated]));
  }
}

function mergeById(events: EventResponse[]): EventResponse[] {
  return [...new Map(events.map((e) => [e.id, e])).values()];
}
