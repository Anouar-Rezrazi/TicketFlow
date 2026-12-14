import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CORRELATION_HEADER, correlationIdInterceptor } from '../http/correlation-id.interceptor';
import { BookingsApi } from './bookings-api';
import { CustomersApi } from './customers-api';
import { EventsApi } from './events-api';

describe('API clients (gateway contracts)', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([correlationIdInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists the public catalogue through /api/events, with an optional trimmed venue', () => {
    const api = TestBed.inject(EventsApi);
    api.listPublished().subscribe();
    api.listPublished('  Olympia ').subscribe();

    expect(http.expectOne((r) => r.url === '/api/events' && !r.params.has('venue')).request.method).toBe('GET');
    expect(http.expectOne((r) => r.url === '/api/events' && r.params.get('venue') === 'Olympia')).toBeTruthy();
  });

  it('uses the event life-cycle endpoints', () => {
    const api = TestBed.inject(EventsApi);
    api.publish(7).subscribe();
    api.close(7).subscribe();

    expect(http.expectOne('/api/events/7/publish').request.method).toBe('POST');
    expect(http.expectOne('/api/events/7/close').request.method).toBe('POST');
  });

  it('posts a BookingRequest and lists bookings by customer', () => {
    const api = TestBed.inject(BookingsApi);
    api.create({ eventId: 3, customerId: 9, seats: 2 }).subscribe();
    api.listByCustomer(9).subscribe();

    const create = http.expectOne('/api/bookings');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({ eventId: 3, customerId: 9, seats: 2 });
    expect(http.expectOne((r) => r.url === '/api/bookings' && r.params.get('customerId') === '9')).toBeTruthy();
  });

  it('tags each request with its own correlation id', () => {
    const api = TestBed.inject(CustomersApi);
    api.get(1).subscribe();
    api.get(2).subscribe();

    const first = http.expectOne('/api/customers/1').request.headers.get(CORRELATION_HEADER);
    const second = http.expectOne('/api/customers/2').request.headers.get(CORRELATION_HEADER);
    expect(first).toBeTruthy();
    expect(second).toBeTruthy();
    expect(first).not.toBe(second);
  });
});
