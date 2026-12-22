import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CustomerResponse } from '../api/models';
import { Auth } from '../auth/auth';
import { CustomerSession } from './customer-session';

const alice: CustomerResponse = {
  id: 4,
  firstName: 'Alice',
  lastName: 'Martin',
  email: 'alice@example.com',
  phone: null,
  createdAt: '2026-01-01T10:00:00Z',
};

describe('CustomerSession', () => {
  const signedIn = signal(true);

  function start(): { session: CustomerSession; http: HttpTestingController } {
    const session = TestBed.inject(CustomerSession);
    TestBed.tick(); // run the sign-in effect
    return { session, http: TestBed.inject(HttpTestingController) };
  }

  beforeEach(() => {
    localStorage.clear();
    signedIn.set(true);
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: Auth, useValue: { isLoggedIn: signedIn } }],
    });
  });

  it('loads the signed-in account\'s own profile', () => {
    const { session, http } = start();
    http.expectOne('/api/v1/customers/me').flush(alice);

    expect(session.customer()).toEqual(alice);
    expect(session.customerId()).toBe(4);
    expect(session.displayName()).toBe('Alice Martin');
  });

  it('does not call the API while signed out', () => {
    signedIn.set(false);
    const { session, http } = start();

    http.expectNone('/api/v1/customers/me');
    expect(session.hasProfile()).toBe(false);
  });

  it('treats "no profile yet" as an empty state, not an error', () => {
    const { session, http } = start();
    http
      .expectOne('/api/v1/customers/me')
      .flush({ status: 404, detail: 'No customer profile is linked to this account yet' }, { status: 404, statusText: 'Not Found' });

    expect(session.hasProfile()).toBe(false);
    expect(session.error()).toBeNull();
    expect(session.loading()).toBe(false);
  });

  it('reports the error when customer-service is down', () => {
    const { session, http } = start();
    http.expectOne('/api/v1/customers/me').flush(null, { status: 503, statusText: 'Service Unavailable' });

    expect(session.error()?.kind).toBe('unavailable');
  });

  it('drops the profile when the user signs out', () => {
    const { session, http } = start();
    http.expectOne('/api/v1/customers/me').flush(alice);

    signedIn.set(false);
    TestBed.tick();

    expect(session.hasProfile()).toBe(false);
  });

  it('no longer keeps a customer number on the device', () => {
    localStorage.setItem('ticketflow.customerId', '4');
    const { http } = start();
    http.expectOne('/api/v1/customers/me').flush(alice);

    expect(localStorage.getItem('ticketflow.customerId')).toBeNull();
    http.expectNone('/api/v1/customers/4');
  });
});
