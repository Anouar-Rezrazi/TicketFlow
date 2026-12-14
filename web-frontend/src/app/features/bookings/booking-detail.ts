import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ApiError, toApiError } from '../../core/api/api-error';
import { BookingsApi } from '../../core/api/bookings-api';
import { EventsApi } from '../../core/api/events-api';
import { BookingResponse, EventResponse } from '../../core/api/models';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { PricePipe } from '../../shared/price.pipe';
import { StatusBadge } from '../../shared/status-badge';

/** Booking status page (RF-08: follow a booking, its payment state and failures). */
@Component({
  selector: 'tf-booking-detail',
  imports: [RouterLink, DatePipe, PricePipe, Loading, ErrorPanel, StatusBadge],
  templateUrl: './booking-detail.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BookingDetail {
  private readonly bookingsApi = inject(BookingsApi);
  private readonly eventsApi = inject(EventsApi);
  private readonly destroyRef = inject(DestroyRef);
  private requests = new Subscription();

  readonly id = input.required<string>();
  /** ?created=1 right after a successful booking. */
  readonly created = input<string | undefined>();

  protected readonly booking = signal<BookingResponse | null>(null);
  protected readonly event = signal<EventResponse | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<ApiError | null>(null);

  protected readonly justCreated = computed(() => !!this.created() && this.booking()?.status === 'CONFIRMED');
  protected readonly total = computed(() => {
    const e = this.event();
    const b = this.booking();
    return e && b ? e.price * b.seats : null;
  });
  protected readonly title = computed(() => this.booking()?.eventTitle ?? this.event()?.title ?? null);

  constructor() {
    effect(() => {
      const id = Number(this.id());
      untracked(() => this.load(id));
    });
  }

  protected load(id = Number(this.id())): void {
    this.requests.unsubscribe();
    this.requests = new Subscription();
    this.loading.set(true);
    this.error.set(null);
    this.requests.add(
      this.bookingsApi
        .get(id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (booking) => {
            this.booking.set(booking);
            this.loading.set(false);
            this.loadEvent(booking.eventId);
          },
          error: (err: unknown) => {
            const apiError = toApiError(err);
            this.error.set(apiError.kind === 'not-found' ? { ...apiError, title: 'Booking not found' } : apiError);
            this.loading.set(false);
          },
        }),
    );
  }

  /** Extra event details (date, venue, price). Optional: the page still works without them. */
  private loadEvent(eventId: number): void {
    this.requests.add(
      this.eventsApi
        .get(eventId)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (event) => this.event.set(event),
          error: () => this.event.set(null),
        }),
    );
  }
}
