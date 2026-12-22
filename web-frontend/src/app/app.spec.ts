import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { Auth } from './core/auth/auth';

describe('App shell', () => {
  beforeEach(async () => {
    localStorage.clear();
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  it('renders the brand, the main navigation and a skip link', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;

    expect(el.querySelector('.brand__name')?.textContent).toContain('TicketFlow');
    const links = [...el.querySelectorAll('nav[aria-label="Main"] a')].map((a) => a.textContent?.trim());
    expect(links).toEqual(['Events', 'My bookings']);
    expect(el.querySelector('.skip-link')?.getAttribute('href')).toBe('#main');
  });

  it('shows the highest role of the signed-in user next to their name', async () => {
    const auth = TestBed.inject(Auth);
    vi.spyOn(auth, 'isLoggedIn').mockReturnValue(true);
    vi.spyOn(auth, 'displayName').mockReturnValue('Ada');
    vi.spyOn(auth, 'roles').mockReturnValue(['CUSTOMER', 'ADMIN', 'ORGANIZER']);
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const badge = (fixture.nativeElement as HTMLElement).querySelector('.account .role-badge');

    expect(badge?.textContent?.trim()).toBe('Admin');
    expect(badge?.getAttribute('data-role')).toBe('ADMIN');
  });

  it('invites a signed-out visitor to sign in or create an account', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const buttons = [...(fixture.nativeElement as HTMLElement).querySelectorAll('.account-bar button')].map((b) => b.textContent?.trim());
    expect(buttons).toEqual(['Create account', 'Sign in']);
  });

  it('shows the organiser link and a sign-out button to a signed-in organiser', async () => {
    const auth = TestBed.inject(Auth);
    vi.spyOn(auth, 'isLoggedIn').mockReturnValue(true);
    vi.spyOn(auth, 'displayName').mockReturnValue('Olivia');
    vi.spyOn(auth, 'hasAnyRole').mockReturnValue(true);
    vi.spyOn(auth, 'roles').mockReturnValue(['CUSTOMER', 'ORGANIZER']);
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;

    expect(el.querySelector('.role-badge')?.textContent?.trim()).toBe('Organiser');
    const links = [...el.querySelectorAll('nav[aria-label="Main"] a')].map((a) => a.textContent?.trim());
    expect(links).toEqual(['Events', 'My bookings', 'Organise']);
    expect(el.querySelector('.account')?.textContent).toContain('Olivia');
    expect(el.querySelector('.account-bar button')?.textContent?.trim()).toBe('Sign out');
  });
});
