import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { debounceTime, Subject, Subscription } from 'rxjs';
import { ApiError, toApiError } from '../../core/api/api-error';
import { EventsApi } from '../../core/api/events-api';
import { EventResponse } from '../../core/api/models';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { Pager } from '../../shared/pager';
import { PricePipe } from '../../shared/price.pipe';

/** RF-01: the public catalogue of PUBLISHED events, with venue filter and text search. */
@Component({
  selector: 'tf-catalog',
  imports: [RouterLink, DatePipe, PricePipe, Loading, ErrorPanel, Pager],
  templateUrl: './catalog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Catalog {
  private readonly api = inject(EventsApi);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;

  protected readonly events = signal<EventResponse[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal<ApiError | null>(null);

  /** Both filters are applied by event-service, on the whole catalogue. */
  protected readonly venue = signal('');
  protected readonly query = signal('');
  /** Choices of the venue picker. If they cannot be loaded, the text search still covers venues. */
  protected readonly venues = signal<string[]>([]);
  private readonly typed = new Subject<void>();

  protected readonly filtered = computed(() => this.query().trim() !== '' || this.venue() !== '');

  constructor() {
    this.typed.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(() => this.load(0));
    this.api
      .venues()
      .pipe(takeUntilDestroyed())
      .subscribe({ next: (venues) => this.venues.set(venues), error: () => this.venues.set([]) });
    this.load();
  }

  protected load(page = this.page()): void {
    this.request?.unsubscribe();
    this.page.set(page);
    this.loading.set(true);
    this.error.set(null);
    this.request = this.api
      .search({ q: this.query(), venue: this.venue(), page })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (result) => {
          if (result.content.length === 0 && result.totalPages > 0) {
            // The catalogue shrank since the last page was shown: go to the new last page.
            this.load(result.totalPages - 1);
            return;
          }
          this.events.set(result.content);
          this.total.set(result.totalElements);
          this.totalPages.set(result.totalPages);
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
    this.typed.next();
  }

  protected onVenue(event: Event): void {
    this.venue.set((event.target as HTMLSelectElement).value);
    this.load(0);
  }

  protected clearFilters(): void {
    this.query.set('');
    this.venue.set('');
    this.load(0);
  }
}
