import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CustomerResponse } from '../api/models';
import { Auth } from '../auth/auth';
import { CustomerSession } from './customer-session';

const KEY = 'ticketflow.customerId';
const alice: CustomerResponse = {
  id: 4,
  firstName: 'Alice',
  lastName: 'Martin',
  email: 'alice@example.com',
  phone: null,
  createdAt: '2026-01-01T10:00:00Z',
};

describe('CustomerSession', () => {
  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    vi.spyOn(TestBed.inject(Auth), 'isLoggedIn').mockReturnValue(true);
  });

  it('does not call the API for a remembered profile while signed out', () => {
    localStorage.setItem(KEY, '4');
    vi.spyOn(TestBed.inject(Auth), 'isLoggedIn').mockReturnValue(false);
    const session = TestBed.inject(CustomerSession);

    TestBed.inject(HttpTestingController).expectNone('/api/v1/customers/4');
    expect(session.customerId()).toBe(4);
  });

  it('starts without a profile and remembers the one it is given', () => {
    const session = TestBed.inject(CustomerSession);
    expect(session.hasProfile()).toBe(false);

    session.use(alice);

    expect(session.displayName()).toBe('Alice Martin');
    expect(localStorage.getItem(KEY)).toBe('4');
  });

  it('reloads a remembered profile on start', () => {
    localStorage.setItem(KEY, '4');
    const session = TestBed.inject(CustomerSession);
    TestBed.inject(HttpTestingController).expectOne('/api/v1/customers/4').flush(alice);

    expect(session.customer()).toEqual(alice);
  });

  it('forgets a remembered profile that customer-service no longer knows', () => {
    localStorage.setItem(KEY, '4');
    const session = TestBed.inject(CustomerSession);
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/customers/4')
      .flush({ status: 404, detail: 'Customer 4 not found' }, { status: 404, statusText: 'Not Found' });

    expect(session.hasProfile()).toBe(false);
    expect(localStorage.getItem(KEY)).toBeNull();
  });

  it('keeps the profile but reports the error when the service is down', () => {
    localStorage.setItem(KEY, '4');
    const session = TestBed.inject(CustomerSession);
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/customers/4')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });

    expect(session.hasProfile()).toBe(true);
    expect(session.error()?.kind).toBe('unavailable');
  });

  it('ignores a corrupted stored id', () => {
    localStorage.setItem(KEY, 'abc');
    expect(TestBed.inject(CustomerSession).hasProfile()).toBe(false);
  });
});
