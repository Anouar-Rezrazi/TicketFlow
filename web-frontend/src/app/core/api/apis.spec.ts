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

  it('searches the public catalogue with paging and trimmed, optional filters', () => {
    const api = TestBed.inject(EventsApi);
    api.search().subscribe();
    api.search({ q: ' jazz ', venue: '  Olympia ', page: 2 }).subscribe();

    expect(http.expectOne('/api/v1/events?page=0&size=20').request.method).toBe('GET');
    expect(http.expectOne('/api/v1/events?page=2&size=20&q=jazz&venue=Olympia')).toBeTruthy();
  });

  it('collects every page of published events for the back office', () => {
    const titles: string[] = [];
    TestBed.inject(EventsApi)
      .listAllPublished()
      .subscribe((events) => titles.push(...events.map((e) => e.title)));

    const page = (n: number, title: string) => ({ content: [{ title }], page: n, size: 100, totalElements: 2, totalPages: 2 });
    http.expectOne('/api/v1/events?page=0&size=100').flush(page(0, 'A'));
    http.expectOne('/api/v1/events?page=1&size=100').flush(page(1, 'B'));
    expect(titles).toEqual(['A', 'B']);
  });

  it('uses the event life-cycle endpoints', () => {
    const api = TestBed.inject(EventsApi);
    api.publish(7).subscribe();
    api.close(7).subscribe();

    expect(http.expectOne('/api/v1/events/7/publish').request.method).toBe('POST');
    expect(http.expectOne('/api/v1/events/7/close').request.method).toBe('POST');
  });

  it('reads drafts through the management endpoint, not the public one', () => {
    const api = TestBed.inject(EventsApi);
    api.get(7).subscribe();
    api.getForManagement(7).subscribe();

    expect(http.expectOne('/api/v1/events/7').request.method).toBe('GET');
    expect(http.expectOne('/api/v1/events/admin/7').request.method).toBe('GET');
  });

  it('posts a BookingRequest and lists the signed-in account\'s bookings', () => {
    const api = TestBed.inject(BookingsApi);
    api.create({ eventId: 3, seats: 2 }).subscribe();
    api.mine(1).subscribe();

    const create = http.expectOne('/api/v1/bookings');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({ eventId: 3, seats: 2 });
    expect(http.expectOne((r) => r.url === '/api/v1/bookings/me' && r.params.get('page') === '1')).toBeTruthy();
  });

  it('reads and changes only the signed-in account\'s profile', () => {
    const api = TestBed.inject(CustomersApi);
    const details = { firstName: 'A', lastName: 'B', email: 'a@b.c', phone: null };
    api.me().subscribe();
    api.updateMe(details).subscribe();
    api.create(details).subscribe();

    expect(http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/customers/me')).toBeTruthy();
    expect(http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/customers/me')).toBeTruthy();
    expect(http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/customers')).toBeTruthy();
  });

  it('tags each request with its own correlation id', () => {
    const api = TestBed.inject(BookingsApi);
    api.get(1).subscribe();
    api.get(2).subscribe();

    const first = http.expectOne('/api/v1/bookings/1').request.headers.get(CORRELATION_HEADER);
    const second = http.expectOne('/api/v1/bookings/2').request.headers.get(CORRELATION_HEADER);
    expect(first).toBeTruthy();
    expect(second).toBeTruthy();
    expect(first).not.toBe(second);
  });
});
