import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiError, toApiError } from '../../core/api/api-error';
import { fromLocalInput, toLocalInput } from '../../core/dates';
import { EventsApi } from '../../core/api/events-api';
import { EventRequest, EventResponse } from '../../core/api/models';
import { ManagedEvents } from '../../core/session/managed-events';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';
import { StatusBadge } from '../../shared/status-badge';

type Field = 'title' | 'description' | 'venue' | 'startsAt' | 'price' | 'capacity';

/** RF-03: create or edit an event. Validation mirrors EventRequest and the Event entity rules. */
@Component({
  selector: 'tf-event-form',
  imports: [ReactiveFormsModule, RouterLink, ErrorPanel, Loading, StatusBadge],
  templateUrl: './event-form.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EventForm {
  private readonly api = inject(EventsApi);
  private readonly managed = inject(ManagedEvents);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  /** Route parameter :id, absent on /admin/events/new. */
  readonly id = input<string | undefined>();

  protected readonly form = inject(NonNullableFormBuilder).group({
    title: ['', [Validators.required, notBlank, Validators.maxLength(150)]],
    description: ['', [Validators.maxLength(2000)]],
    venue: ['', [Validators.required, notBlank]],
    startsAt: ['', [Validators.required, future]],
    price: [0 as number | null, [Validators.required, Validators.min(0), Validators.max(99_999_999.99), twoDecimals]],
    capacity: [100 as number | null, [Validators.required, Validators.min(1), integer]],
  });

  protected readonly original = signal<EventResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly loadError = signal<ApiError | null>(null);
  protected readonly saving = signal(false);
  protected readonly saveError = signal<ApiError | null>(null);
  protected readonly submitted = signal(false);

  protected readonly isNew = computed(() => !this.id());
  protected readonly locked = computed(() => this.original()?.status === 'CLOSED');
  protected readonly minCapacity = computed(() => {
    const o = this.original();
    return o?.status === 'PUBLISHED' ? o.capacity : 1;
  });

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => (id ? this.load(Number(id)) : this.reset()));
    });
  }

  protected load(id = Number(this.id())): void {
    this.loading.set(true);
    this.loadError.set(null);
    this.api
      .getForManagement(id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (event) => {
          this.managed.add(event.id);
          this.original.set(event);
          this.form.reset({
            title: event.title,
            description: event.description ?? '',
            venue: event.venue,
            startsAt: toLocalInput(event.startsAt),
            price: event.price,
            capacity: event.capacity,
          });
          // Business rule: a published event's capacity can only grow.
          this.form.controls.capacity.setValidators([Validators.required, Validators.min(this.minCapacity()), integer]);
          this.form.controls.capacity.updateValueAndValidity();
          if (event.status === 'CLOSED') {
            this.form.disable();
          } else {
            this.form.enable();
          }
          this.loading.set(false);
        },
        error: (err: unknown) => {
          this.loadError.set(toApiError(err));
          this.loading.set(false);
        },
      });
  }

  private reset(): void {
    this.original.set(null);
    this.form.enable();
    this.form.reset();
  }

  protected fieldError(name: Field): string | null {
    const c = this.form.controls[name];
    if (!c.invalid || !(c.touched || this.submitted())) {
      return null;
    }
    const e = c.errors ?? {};
    if (e['required']) {
      return {
        title: 'Give the event a title.',
        description: '',
        venue: 'Say where it takes place.',
        startsAt: 'Choose a date and time.',
        price: 'Set a price (0 for a free event).',
        capacity: 'Set the number of seats.',
      }[name];
    }
    if (e['maxlength']) {
      return `Keep it under ${e['maxlength'].requiredLength} characters.`;
    }
    if (e['future']) {
      return 'The event must start in the future.';
    }
    if (e['decimals']) {
      return 'Use at most 2 decimals.';
    }
    if (e['integer']) {
      return 'Use a whole number.';
    }
    if (e['min']) {
      return name === 'capacity' && this.minCapacity() > 1
        ? `A published event cannot go below its current ${this.minCapacity()} seats.`
        : `Must be at least ${e['min'].min}.`;
    }
    if (e['max']) {
      return 'That amount is too large.';
    }
    return 'Check this value.';
  }

  protected save(): void {
    this.submitted.set(true);
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving() || this.locked()) {
      return;
    }
    const raw = this.form.getRawValue();
    const request: EventRequest = {
      title: raw.title.trim(),
      description: raw.description.trim() || null,
      venue: raw.venue.trim(),
      startsAt: fromLocalInput(raw.startsAt)!,
      price: Number(raw.price),
      capacity: Number(raw.capacity),
    };
    const original = this.original();
    const call = original ? this.api.update(original.id, request) : this.api.create(request);

    this.saving.set(true);
    this.saveError.set(null);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (saved) => {
        this.managed.add(saved.id);
        this.saving.set(false);
        this.form.markAsPristine();
        this.router.navigate(['/admin/events']);
      },
      error: (err: unknown) => {
        this.saveError.set(toApiError(err));
        this.saving.set(false);
      },
    });
  }
}

function notBlank(c: AbstractControl<string>): ValidationErrors | null {
  return typeof c.value === 'string' && c.value !== '' && c.value.trim() === '' ? { required: true } : null;
}

function future(c: AbstractControl<string>): ValidationErrors | null {
  const iso = fromLocalInput(c.value);
  return iso && new Date(iso).getTime() <= Date.now() ? { future: true } : null;
}

function twoDecimals(c: AbstractControl<number | null>): ValidationErrors | null {
  // Tolerance absorbs binary floating-point noise (0.1 * 100 = 10.000000000000002).
  return c.value !== null && Math.abs(c.value * 100 - Math.round(c.value * 100)) > 1e-6 ? { decimals: true } : null;
}

function integer(c: AbstractControl<number | null>): ValidationErrors | null {
  return c.value !== null && !Number.isInteger(c.value) ? { integer: true } : null;
}
