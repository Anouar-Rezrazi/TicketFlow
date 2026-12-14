import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ApiError, toApiError } from '../../core/api/api-error';
import { BookingsApi } from '../../core/api/bookings-api';
import { BookingResponse } from '../../core/api/models';
import { CustomerSession } from '../../core/session/customer-session';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { StatusBadge } from '../../shared/status-badge';

/** RF-08: the customer's bookings, newest first. */
@Component({
  selector: 'tf-my-bookings',
  imports: [RouterLink, DatePipe, Loading, ErrorPanel, StatusBadge],
  templateUrl: './my-bookings.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MyBookings {
  private readonly api = inject(BookingsApi);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly session = inject(CustomerSession);
  private request?: Subscription;

  protected readonly bookings = signal<BookingResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal<ApiError | null>(null);
  /** booking-service returns a null title when event-service is unreachable (degraded mode). */
  protected readonly missingTitles = computed(() => this.bookings().some((b) => !b.eventTitle));

  constructor() {
    effect(() => {
      const customerId = this.session.customerId();
      untracked(() => this.load(customerId));
    });
  }

  protected load(customerId = this.session.customerId()): void {
    this.request?.unsubscribe();
    this.bookings.set([]);
    this.error.set(null);
    if (customerId === null) {
      this.loading.set(false);
      return;
    }
    this.loading.set(true);
    this.request = this.api
      .listByCustomer(customerId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (bookings) => {
          this.bookings.set(bookings);
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.error.set(toApiError(err));
          this.loading.set(false);
        },
      });
  }
}
