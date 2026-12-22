import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiError, toApiError } from '../../core/api/api-error';
import { CustomersApi } from '../../core/api/customers-api';
import { CustomerRequest, CustomerResponse } from '../../core/api/models';
import { Auth } from '../../core/auth/auth';
import { CustomerSession } from '../../core/session/customer-session';
import { ErrorPanel } from '../../shared/error-panel';
import { Loading } from '../../shared/loading';

/** RF-02: create or update the signed-in account's customer profile, used for bookings. */
@Component({
  selector: 'tf-profile',
  imports: [ReactiveFormsModule, RouterLink, ErrorPanel, Loading],
  templateUrl: './profile.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Profile {
  private readonly api = inject(CustomersApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly session = inject(CustomerSession);
  protected readonly auth = inject(Auth);

  /** ?returnUrl=... to go back where the user was (e.g. the event they wanted to book). */
  readonly returnUrl = input<string | undefined>();

  // Mirrors CustomerRequest's server-side constraints (@NotBlank, @Email).
  protected readonly form = inject(NonNullableFormBuilder).group({
    firstName: ['', [Validators.required, notBlank]],
    lastName: ['', [Validators.required, notBlank]],
    email: ['', [Validators.required, Validators.email]],
    phone: [''],
  });

  protected readonly submitted = signal(false);
  protected readonly saving = signal(false);
  protected readonly saveError = signal<ApiError | null>(null);
  protected readonly savedAt = signal<Date | null>(null);

  protected readonly editing = computed(() => this.session.customer() !== null);

  constructor() {
    // Fill the form whenever the remembered profile (re)loads.
    effect(() => {
      const customer = this.session.customer();
      if (customer) {
        this.form.reset({
          firstName: customer.firstName,
          lastName: customer.lastName,
          email: customer.email,
          phone: customer.phone ?? '',
        });
        this.submitted.set(false);
      }
    });
  }

  protected fieldError(name: 'firstName' | 'lastName' | 'email'): string | null {
    const control: AbstractControl = this.form.controls[name];
    if (!control.invalid || !(control.touched || this.submitted())) {
      return null;
    }
    if (control.hasError('taken')) {
      return 'Another account already uses this email address.';
    }
    if (control.hasError('email')) {
      return 'Enter a valid email address, like name@example.com.';
    }
    return name === 'email' ? 'Enter your email address.' : `Enter your ${name === 'firstName' ? 'first' : 'last'} name.`;
  }

  protected save(): void {
    this.submitted.set(true);
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) {
      return;
    }
    const raw = this.form.getRawValue();
    const request: CustomerRequest = {
      firstName: raw.firstName.trim(),
      lastName: raw.lastName.trim(),
      email: raw.email.trim(),
      phone: raw.phone.trim() || null,
    };
    const creating = !this.session.hasProfile();
    const call = creating ? this.api.create(request) : this.api.updateMe(request);

    this.saving.set(true);
    this.saveError.set(null);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (customer) => {
        this.saving.set(false);
        this.done(customer, creating);
      },
      error: (err: unknown) => {
        const apiError = toApiError(err);
        this.saving.set(false);
        if (apiError.kind === 'conflict' && creating && /already has a customer profile/.test(apiError.message)) {
          // Created meanwhile in another tab or device: show that profile instead.
          this.session.refresh();
        } else if (apiError.kind === 'conflict') {
          // DuplicateEmailException (409): point at the field instead of a generic banner.
          this.form.controls.email.setErrors({ taken: true });
        } else {
          this.saveError.set(apiError);
        }
      },
    });
  }

  private done(customer: CustomerResponse, created: boolean): void {
    this.session.use(customer);
    this.savedAt.set(new Date());
    const target = safeReturnUrl(this.returnUrl());
    if (created && target) {
      this.router.navigateByUrl(target);
    }
  }
}

function notBlank(control: AbstractControl<string>) {
  return typeof control.value === 'string' && control.value.trim() === '' && control.value !== '' ? { required: true } : null;
}

/** Only in-app paths: never follow an absolute or protocol-relative URL from the query string. */
export function safeReturnUrl(url: string | undefined | null): string | null {
  return url && url.startsWith('/') && !url.startsWith('//') && !url.startsWith('/\\') ? url : null;
}
