import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BookingResponse } from '../../core/api/models';
import { BookingDetail } from './booking-detail';

function booking(overrides: Partial<BookingResponse> = {}): BookingResponse {
  return {
    id: 7,
    eventId: 1,
    customerId: 4,
    seats: 2,
    status: 'PENDING',
    eventTitle: 'Gnawa Festival',
    createdAt: '2030-01-01T10:00:00Z',
    expiresAt: new Date(Date.now() + 5 * 60_000).toISOString(),
    ...overrides,
  };
}

describe('BookingDetail', () => {
  let fixture: ComponentFixture<BookingDetail>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function open(b: BookingResponse) {
    fixture = TestBed.createComponent(BookingDetail);
    fixture.componentRef.setInput('id', String(b.id));
    fixture.detectChanges();
    http.expectOne(`/api/v1/bookings/${b.id}`).flush(b);
    http.match(`/api/v1/events/${b.eventId}`).forEach((r) => r.flush(null, { status: 503, statusText: 'down' }));
    await fixture.whenStable();
    el = fixture.nativeElement as HTMLElement;
  }

  function button(label: RegExp): HTMLButtonElement {
    const found = [...el.querySelectorAll('button')].find((b) => label.test(b.textContent ?? ''));
    if (!found) {
      throw new Error(`no button matching ${label}`);
    }
    return found;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [BookingDetail],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    fixture?.destroy();
    vi.restoreAllMocks();
  });

  it('shows a running hold with its countdown, and confirms it', async () => {
    await open(booking());

    expect(el.querySelector('.countdown')?.textContent).toMatch(/^[45]:\d\d$/);
    expect(el.textContent).not.toContain('confirmed as soon as they are created');

    button(/Confirm booking/).click();
    await fixture.whenStable();
    expect(button(/Confirming/).disabled).toBe(true);

    http.expectOne({ method: 'POST', url: '/api/v1/bookings/7/confirm' })
      .flush(booking({ status: 'CONFIRMED', expiresAt: null, eventTitle: null }));
    await fixture.whenStable();

    expect(el.textContent).toContain('Your seats are confirmed.');
    expect(el.querySelector('.stub__title')?.textContent).toContain('Gnawa Festival');
    expect(el.querySelector('.countdown')).toBeNull();
  });

  it('shows the hold as expired when confirming is too late (410)', async () => {
    await open(booking());

    button(/Confirm booking/).click();
    http.expectOne('/api/v1/bookings/7/confirm').flush(
      { status: 410, detail: 'Booking 7 has expired; its seats were released. Please book again.' },
      { status: 410, statusText: 'Gone' },
    );
    await fixture.whenStable();

    expect(el.textContent).toContain('was not confirmed in time');
    expect(el.querySelector('a.btn--primary[href="/events/1"]')?.textContent).toContain('Book again');
  });

  it('cancels only after the user agrees', async () => {
    await open(booking({ status: 'CONFIRMED', expiresAt: null }));
    const ask = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);

    button(/Cancel booking/).click();
    http.expectNone('/api/v1/bookings/7/cancel');

    button(/Cancel booking/).click();
    http.expectOne({ method: 'POST', url: '/api/v1/bookings/7/cancel' }).flush(booking({ status: 'CANCELLED', expiresAt: null }));
    await fixture.whenStable();

    expect(ask).toHaveBeenCalledTimes(2);
    expect(el.textContent).toContain('was cancelled and its seats were released');
  });

  it('explains an expired booking and offers to book again', async () => {
    await open(booking({ status: 'EXPIRED', expiresAt: null }));

    expect(el.textContent).toContain('was not confirmed in time');
    expect(el.querySelectorAll('button')).toHaveLength(0);
  });
});
