import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { APP_CONFIG } from './api-config';
import { CustomerRequest, CustomerResponse } from './models';

/** customer-service, routed by the gateway under /api/v1/customers. */
@Injectable({ providedIn: 'root' })
export class CustomersApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${inject(APP_CONFIG).apiBase}/customers`;

  get(id: number) {
    return this.http.get<CustomerResponse>(`${this.base}/${id}`);
  }

  create(request: CustomerRequest) {
    return this.http.post<CustomerResponse>(this.base, request);
  }

  update(id: number, request: CustomerRequest) {
    return this.http.put<CustomerResponse>(`${this.base}/${id}`, request);
  }
}
