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

  /** Right after booking: the seats are held and must still be confirmed. */
  protected readonly justCreated = computed(() => !!this.created() && this.booking()?.status === 'PENDING');

  /** Which button is working, so both are disabled meanwhile and a double click sends one request. */
  protected readonly busy = signal<'confirm' | 'cancel' | null>(null);
  protected readonly actionError = signal<ApiError | null>(null);

  /** Ticks every second while a hold is running, for the countdown. */
  private readonly now = signal(Date.now());
  /** Milliseconds left on a PENDING hold, or null when there is no running hold. */
  protected readonly holdLeftMs = computed(() => {
    const b = this.booking();
    if (b?.status !== 'PENDING' || !b.expiresAt) {
      return null;
    }
    return Math.max(0, new Date(b.expiresAt).getTime() - this.now());
  });
  protected readonly holdLeft = computed(() => {
    const ms = this.holdLeftMs();
    if (ms === null) {
      return null;
    }
    const s = Math.ceil(ms / 1000);
    return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
  });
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

    // Countdown: tick only while a hold is running. When it reaches zero, the hold is over
    // server-side too (the expiry job frees the seats); show that instead of a dead button.
    effect((onCleanup) => {
      if (this.booking()?.status !== 'PENDING') {
        return;
      }
      const timer = setInterval(() => {
        this.now.set(Date.now());
        if (this.holdLeftMs() === 0) {
          clearInterval(timer);
          untracked(() => this.expireLocally());
        }
      }, 1000);
      onCleanup(() => clearInterval(timer));
    });
  }

  protected confirmBooking(): void {
    this.act('confirm');
  }

  protected cancelBooking(): void {
    const b = this.booking();
    const what = b?.status === 'CONFIRMED' ? 'your confirmed seats' : 'your held seats';
    if (b && confirm(`Cancel booking #${b.id}? ${what[0].toUpperCase() + what.slice(1)} go back on sale.`)) {
      this.act('cancel');
    }
  }

  private act(action: 'confirm' | 'cancel'): void {
    const b = this.booking();
    if (!b || this.busy()) {
      return;
    }
    this.busy.set(action);
    this.actionError.set(null);
    const request = action === 'confirm' ? this.bookingsApi.confirm(b.id) : this.bookingsApi.cancel(b.id);
    this.requests.add(
      request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (updated) => {
          // The response has no event title: keep the one already shown.
          this.booking.set({ ...updated, eventTitle: updated.eventTitle ?? b.eventTitle });
          this.busy.set(null);
        },
        error: (err: unknown) => {
          const apiError = toApiError(err);
          this.busy.set(null);
          if (apiError.kind === 'expired') {
            this.expireLocally();
          } else {
            this.actionError.set(apiError);
          }
        },
      }),
    );
  }

  /** The hold ran out: show the booking as expired without waiting for the next refresh. */
  private expireLocally(): void {
    const b = this.booking();
    if (b?.status === 'PENDING') {
      this.booking.set({ ...b, status: 'EXPIRED', expiresAt: null });
    }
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
