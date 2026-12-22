import { computed, effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { ApiError, toApiError } from '../api/api-error';
import { CustomersApi } from '../api/customers-api';
import { CustomerResponse } from '../api/models';
import { Auth } from '../auth/auth';
import { writeStored } from '../storage';

/** Where the app used to remember a customer number before step-10. */
const LEGACY_STORAGE_KEY = 'ticketflow.customerId';

/**
 * The customer profile of the signed-in account.
 *
 * Since step-10 a profile belongs to a Keycloak account, so the app simply asks customer-service
 * for "mine" (GET /customers/me) whenever someone signs in. Nothing is remembered in the browser:
 * the same profile follows the user on every device, and nobody can pick someone else's.
 */
@Injectable({ providedIn: 'root' })
export class CustomerSession {
  private readonly api = inject(CustomersApi);
  private readonly auth = inject(Auth);
  private request?: Subscription;

  private readonly _customer = signal<CustomerResponse | null>(null);
  private readonly _loading = signal(false);
  private readonly _error = signal<ApiError | null>(null);

  readonly customer = this._customer.asReadonly();
  readonly loading = this._loading.asReadonly();
  readonly error = this._error.asReadonly();
  readonly customerId = computed(() => this._customer()?.id ?? null);
  readonly hasProfile = computed(() => this._customer() !== null);
  readonly displayName = computed(() => {
    const c = this._customer();
    return c ? `${c.firstName} ${c.lastName}` : null;
  });

  constructor() {
    writeStored(LEGACY_STORAGE_KEY, null); // the customer number is no longer kept on the device
    // Load the profile when someone signs in, drop it when they sign out.
    effect(() => {
      const signedIn = this.auth.isLoggedIn();
      untracked(() => (signedIn ? this.refresh() : this.forget()));
    });
  }

  /** Loads the signed-in account's profile. No profile yet (404) is not an error. */
  refresh(): void {
    this.request?.unsubscribe();
    this._loading.set(true);
    this._error.set(null);
    this.request = this.api.me().subscribe({
      next: (customer) => {
        this._customer.set(customer);
        this._loading.set(false);
      },
      error: (err: unknown) => {
        const apiError = toApiError(err);
        this._loading.set(false);
        if (apiError.kind === 'not-found') {
          this._customer.set(null);
        } else {
          this._error.set(apiError);
        }
      },
    });
  }

  /** The profile was just created or saved. */
  use(customer: CustomerResponse): void {
    this._customer.set(customer);
    this._error.set(null);
  }

  forget(): void {
    this.request?.unsubscribe();
    this._customer.set(null);
    this._loading.set(false);
    this._error.set(null);
  }
}
