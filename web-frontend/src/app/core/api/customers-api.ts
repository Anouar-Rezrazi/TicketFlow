import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { APP_CONFIG } from './api-config';
import { CustomerRequest, CustomerResponse } from './models';

/**
 * customer-service, routed by the gateway under /api/v1/customers.
 * A profile belongs to the signed-in account (step-10): the app only ever reads and changes "mine".
 */
@Injectable({ providedIn: 'root' })
export class CustomersApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${inject(APP_CONFIG).apiBase}/customers`;

  /** The signed-in account's profile; 404 when it has none yet. */
  me() {
    return this.http.get<CustomerResponse>(`${this.base}/me`);
  }

  /** Creates the signed-in account's profile (409 if it already has one, or the email is taken). */
  create(request: CustomerRequest) {
    return this.http.post<CustomerResponse>(this.base, request);
  }

  updateMe(request: CustomerRequest) {
    return this.http.put<CustomerResponse>(`${this.base}/me`, request);
  }
}
