import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { EventResponse } from '../../core/api/models';
import { Catalog } from './catalog';

const event = (id: number): EventResponse => ({
  id,
  title: `Event ${id}`,
  description: null,
  venue: 'Rabat',
  startsAt: '2030-06-20T20:00:00Z',
  price: 10,
  capacity: 5,
  status: 'PUBLISHED',
  createdAt: '2026-01-01T00:00:00Z',
});

describe('Catalog', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<Catalog>;
  const el = () => fixture.nativeElement as HTMLElement;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Catalog);
    http.expectOne('/api/v1/events/venues').flush(['Rabat']);
    http
      .expectOne('/api/v1/events?page=0&size=20')
      .flush({ content: [event(1)], page: 0, size: 20, totalElements: 21, totalPages: 2 });
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('shows the total of all pages and loads the next one', () => {
    expect(el().querySelector('.result-count')?.textContent).toContain('21 events');
    expect(el().querySelector('.pager')?.textContent).toContain('Page 1 of 2');

    el().querySelectorAll<HTMLButtonElement>('.pager button')[1].click();
    http
      .expectOne('/api/v1/events?page=1&size=20')
      .flush({ content: [event(2)], page: 1, size: 20, totalElements: 21, totalPages: 2 });
    fixture.detectChanges();
    expect(el().querySelector('.ticket__title')?.textContent).toContain('Event 2');
  });

  it('searches on the server from page 1, once typing pauses', () => {
    const search = el().querySelector<HTMLInputElement>('#search')!;
    for (const text of ['j', 'ja', 'jazz']) {
      search.value = text;
      search.dispatchEvent(new Event('input'));
    }
    http.expectNone((r) => r.params.has('q'));
    vi.advanceTimersByTime(300);
    http
      .expectOne('/api/v1/events?page=0&size=20&q=jazz')
      .flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    fixture.detectChanges();
    expect(el().textContent).toContain('No events match');
  });
});
