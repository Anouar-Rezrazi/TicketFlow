import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ApiError, toApiError } from '../../core/api/api-error';
import { BookingsApi, newIdempotencyKey } from '../../core/api/bookings-api';
import { EventsApi } from '../../core/api/events-api';
import { EventResponse } from '../../core/api/models';
import { Auth } from '../../core/auth/auth';
import { CustomerSession } from '../../core/session/customer-session';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { PricePipe } from '../../shared/price.pipe';
import { StatusBadge } from '../../shared/status-badge';

/** RF-01 detail + RF-04 booking form. */
@Component({
  selector: 'tf-event-detail',
  imports: [RouterLink, DatePipe, PricePipe, Loading, ErrorPanel, StatusBadge],
  templateUrl: './event-detail.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EventDetail {
  private readonly eventsApi = inject(EventsApi);
  private readonly bookingsApi = inject(BookingsApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly session = inject(CustomerSession);
  protected readonly auth = inject(Auth);
  private requests = new Subscription();

  /** Route parameter :id (component input binding). */
  readonly id = input.required<string>();

  protected readonly event = signal<EventResponse | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<ApiError | null>(null);

  /** Seats already held by bookings, or null when booking-service could not tell us. */
  protected readonly bookedSeats = signal<number | null>(null);
  protected readonly availabilityLoading = signal(false);

  protected readonly seats = signal(1);
  protected readonly submitting = signal(false);
  protected readonly bookingError = signal<ApiError | null>(null);
  /** Idempotency key of the current booking attempt: a retry or double submit reuses it, so only one booking is created. */
  private attemptKey: string | null = null;

  protected readonly bookable = computed(() => this.event()?.status === 'PUBLISHED' && !this.isPast());
  protected readonly isPast = computed(() => {
    const e = this.event();
    return e ? new Date(e.startsAt).getTime() < Date.now() : false;
  });
  protected readonly remaining = computed(() => {
    const e = this.event();
    const booked = this.bookedSeats();
    return e && booked !== null ? Math.max(e.capacity - booked, 0) : null;
  });
  protected readonly soldOut = computed(() => this.remaining() === 0);
  protected readonly total = computed(() => (this.event()?.price ?? 0) * this.seats());
  protected readonly seatsError = computed(() => {
    const n = this.seats();
    const left = this.remaining();
    if (!Number.isInteger(n) || n < 1) {
      return 'Choose at least 1 seat.';
    }
    if (left !== null && n > left) {
      return left === 1 ? 'Only 1 seat is left.' : `Only ${left} seats are left.`;
    }
    return null;
  });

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
    this.bookingError.set(null);

    if (!Number.isInteger(id) || id < 1) {
      this.loading.set(false);
      this.error.set({ kind: 'not-found', status: 404, title: 'Event not found', message: 'This link does not point to a valid event.' });
      return;
    }

    this.requests.add(
      this.eventsApi
        .get(id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (event) => {
            this.event.set(event);
            this.loading.set(false);
          },
          error: (err: unknown) => {
            const apiError = toApiError(err);
            this.error.set(apiError.kind === 'not-found' ? { ...apiError, title: 'Event not found' } : apiError);
            this.loading.set(false);
          },
        }),
    );
    this.loadAvailability(id);
  }

  /**
   * Remaining seats = capacity minus the seats booking-service counts as held. It is an indication for the visitor, not a guarantee: the
   * real check is the atomic reservation in booking-service (RF-04), which answers 409 when the seats are gone.
   */
  private loadAvailability(id: number): void {
    this.availabilityLoading.set(true);
    this.requests.add(
      this.bookingsApi
        .bookedSeats(id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: ({ seats }) => {
            this.bookedSeats.set(seats);
            this.availabilityLoading.set(false);
          },
          error: () => {
            this.bookedSeats.set(null);
            this.availabilityLoading.set(false);
          },
        }),
    );
  }

  protected onSeats(event: Event): void {
    this.seats.set(Number((event.target as HTMLInputElement).value));
    this.bookingError.set(null);
    this.attemptKey = null; // a different request needs a new key
  }

  protected step(delta: number): void {
    const next = Math.max(1, this.seats() + delta);
    const left = this.remaining();
    this.seats.set(left !== null && left > 0 ? Math.min(next, left) : next);
    this.bookingError.set(null);
    this.attemptKey = null; // a different request needs a new key
  }

  protected book(): void {
    const event = this.event();
    const customerId = this.session.customerId();
    if (!event || customerId === null || this.seatsError() || this.submitting()) {
      return;
    }
    this.submitting.set(true);
    this.bookingError.set(null);
    const key = (this.attemptKey ??= newIdempotencyKey());
    this.bookingsApi
      .create({ eventId: event.id, seats: this.seats() }, key) // booked for the signed-in account's profile
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (booking) => {
          this.attemptKey = null;
          this.router.navigate(['/bookings', booking.id], { queryParams: { created: 1 } });
        },
        error: (err: unknown) => {
          const apiError = toApiError(err);
          this.submitting.set(false);
          this.bookingError.set(apiError);
          if (apiError.kind === 'conflict') {
            // The event changed state (closed meanwhile): show the fresh status.
            this.load(event.id);
          }
        },
      });
  }

  protected profileLink(): string {
    return this.router.url;
  }
}
