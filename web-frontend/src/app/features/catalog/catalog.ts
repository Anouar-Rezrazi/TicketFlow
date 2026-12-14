import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ApiError, toApiError } from '../../core/api/api-error';
import { EventsApi } from '../../core/api/events-api';
import { EventResponse } from '../../core/api/models';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { PricePipe } from '../../shared/price.pipe';

/** RF-01: the public catalogue of PUBLISHED events, with venue filter and text search. */
@Component({
  selector: 'tf-catalog',
  imports: [RouterLink, DatePipe, PricePipe, Loading, ErrorPanel],
  templateUrl: './catalog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Catalog {
  private readonly api = inject(EventsApi);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;

  protected readonly events = signal<EventResponse[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal<ApiError | null>(null);

  /** Venue filter, applied by event-service (?venue=). */
  protected readonly venue = signal('');
  /** Venues seen in the unfiltered catalogue, used to fill the venue picker. */
  protected readonly venues = signal<string[]>([]);
  /** Free-text search, applied in the browser on the loaded list. */
  protected readonly query = signal('');

  protected readonly visible = computed(() => {
    const q = this.query().trim().toLowerCase();
    if (!q) {
      return this.events();
    }
    return this.events().filter((e) =>
      [e.title, e.venue, e.description ?? ''].some((text) => text.toLowerCase().includes(q)),
    );
  });

  protected readonly filtered = computed(() => this.query().trim() !== '' || this.venue() !== '');

  constructor() {
    this.load();
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(null);
    const venue = this.venue();
    this.request = this.api
      .listPublished(venue)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (events) => {
          this.events.set(events);
          if (!venue) {
            this.venues.set(
              [...new Set(events.map((e) => e.venue.trim()))].sort((a, b) => a.localeCompare(b)),
            );
          }
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.error.set(toApiError(err));
          this.loading.set(false);
        },
      });
  }

  protected onSearch(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }

  protected onVenue(event: Event): void {
    this.venue.set((event.target as HTMLSelectElement).value);
    this.load();
  }

  protected clearFilters(): void {
    this.query.set('');
    if (this.venue() !== '') {
      this.venue.set('');
      this.load();
    }
  }
}
