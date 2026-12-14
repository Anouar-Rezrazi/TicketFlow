import { computed, inject, Injectable, signal } from '@angular/core';
import { ApiError, toApiError } from '../api/api-error';
import { CustomersApi } from '../api/customers-api';
import { CustomerResponse } from '../api/models';
import { readStored, writeStored } from '../storage';

const STORAGE_KEY = 'ticketflow.customerId';

/**
 * The customer this browser acts for.
 *
 * TicketFlow has no authentication yet (Keycloak arrives at step-08), so the app simply
 * remembers a customer id on this device. This is a convenience, not access control:
 * anyone who knows an id can use it until the services check identities server-side.
 */
@Injectable({ providedIn: 'root' })
export class CustomerSession {
  private readonly api = inject(CustomersApi);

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
    if (this._customerId() !== null) {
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
