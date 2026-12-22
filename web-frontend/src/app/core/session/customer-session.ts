import { computed, inject, Injectable, signal } from '@angular/core';
import { ApiError, toApiError } from '../api/api-error';
import { CustomersApi } from '../api/customers-api';
import { Auth } from '../auth/auth';
import { CustomerResponse } from '../api/models';
import { readStored, writeStored } from '../storage';

const STORAGE_KEY = 'ticketflow.customerId';

/**
 * The customer this browser acts for.
 *
 * Signing in (Keycloak) proves who the user is, but the customer profile is not bound to the
 * Keycloak account yet (step-10): the app still remembers the customer id on this device.
 * The services require a signed-in user with the CUSTOMER role, not the owner of the profile.
 */
@Injectable({ providedIn: 'root' })
export class CustomerSession {
  private readonly api = inject(CustomersApi);
  private readonly auth = inject(Auth);

  private readonly _customerId = signal<number | null>(parseId(readStored(STORAGE_KEY)));
  private readonly _customer = signal<CustomerResponse | null>(null);
  private readonly _loading = signal(false);
  private readonly _error = signal<ApiError | null>(null);

  readonly customerId = this._customerId.asReadonly();
  readonly customer = this._customer.asReadonly();
  readonly loading = this._loading.asReadonly();
  readonly error = this._error.asReadonly();
  readonly hasProfile = computed(() => this._customerId() !== null);
  readonly displayName = computed(() => {
    const c = this._customer();
    return c ? `${c.firstName} ${c.lastName}` : null;
  });

  constructor() {
    // Reading a profile needs a token: without one it would only produce a 401.
    if (this._customerId() !== null && this.auth.isLoggedIn()) {
      this.refresh();
    }
  }

  /** Reloads the remembered profile; forgets it if customer-service no longer knows it. */
  refresh(): void {
    const id = this._customerId();
    if (id === null) {
      return;
    }
    this._loading.set(true);
    this._error.set(null);
    this.api.get(id).subscribe({
      next: (customer) => {
        this._customer.set(customer);
        this._loading.set(false);
      },
      error: (err: unknown) => {
        const apiError = toApiError(err);
        this._loading.set(false);
        if (apiError.kind === 'not-found') {
          this.forget();
        } else {
          this._error.set(apiError);
        }
      },
    });
  }

  use(customer: CustomerResponse): void {
    this._customerId.set(customer.id);
    this._customer.set(customer);
    this._error.set(null);
    writeStored(STORAGE_KEY, String(customer.id));
  }

  forget(): void {
    this._customerId.set(null);
    this._customer.set(null);
    this._error.set(null);
    writeStored(STORAGE_KEY, null);
  }
}

function parseId(raw: string | null): number | null {
  const id = Number(raw);
  return raw !== null && Number.isInteger(id) && id > 0 ? id : null;
}
