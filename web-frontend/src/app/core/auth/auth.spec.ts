import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { HttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Auth } from './auth';
import { authInterceptor } from './auth.interceptor';

/** A JWT with the given payload (the app never checks the signature, the servers do). */
function jwt(payload: object): string {
  const b64 = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
  return `${b64({ alg: 'RS256' })}.${b64(payload)}.signature`;
}

const ACCESS = jwt({ sub: 'u1', preferred_username: 'customer', name: 'Customer Demo', realm_access: { roles: ['CUSTOMER'] } });

describe('Auth', () => {
  let auth: Auth;
  let redirects: string[];
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    sessionStorage.clear();
    fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    auth = TestBed.inject(Auth);
    redirects = [];
    vi.spyOn(auth as unknown as { redirect: (url: string) => void }, 'redirect').mockImplementation((url) => {
      redirects.push(url);
    });
  });

  afterEach(() => vi.unstubAllGlobals());

  function tokenResponse(expiresIn = 300) {
    return { ok: true, json: async () => ({ access_token: ACCESS, refresh_token: 'r1', id_token: 'i1', expires_in: expiresIn }) };
  }

  async function signIn(expiresIn = 300) {
    await auth.login('/bookings');
    const state = new URL(redirects.at(-1)!).searchParams.get('state')!;
    fetchMock.mockResolvedValueOnce(tokenResponse(expiresIn));
    return auth.completeLogin(new URLSearchParams({ code: 'c1', state }));
  }

  it('sends the browser to Keycloak with a PKCE challenge, then redeems the code', async () => {
    await auth.login('/bookings');
    const url = new URL(redirects[0]);
    expect(url.origin + url.pathname).toBe('http://localhost:8180/realms/ticketflow/protocol/openid-connect/auth');
    expect(url.searchParams.get('client_id')).toBe('ticketflow-web');
    expect(url.searchParams.get('code_challenge_method')).toBe('S256');
    expect(url.searchParams.get('code_challenge')).toBeTruthy();

    fetchMock.mockResolvedValueOnce(tokenResponse());
    const returnUrl = await auth.completeLogin(new URLSearchParams({ code: 'c1', state: url.searchParams.get('state')! }));

    expect(returnUrl).toBe('/bookings');
    const body = fetchMock.mock.calls[0][1].body as URLSearchParams;
    expect(body.get('grant_type')).toBe('authorization_code');
    expect(body.get('code_verifier')).toBeTruthy();
    expect(auth.isLoggedIn()).toBe(true);
    expect(auth.displayName()).toBe('Customer Demo');
    expect(auth.hasAnyRole('CUSTOMER')).toBe(true);
    expect(auth.hasAnyRole('ORGANIZER', 'ADMIN')).toBe(false);
  });

  it('refuses a callback whose state does not match, and a replayed one', async () => {
    await auth.login('/bookings');
    await expect(auth.completeLogin(new URLSearchParams({ code: 'c1', state: 'forged' }))).rejects.toThrow();
    await expect(auth.completeLogin(new URLSearchParams({ code: 'c1', state: 'forged' }))).rejects.toThrow();
    expect(fetchMock).not.toHaveBeenCalled();
    expect(auth.isLoggedIn()).toBe(false);
  });

  it('adds the token to API calls only', async () => {
    await signIn();
    const http = TestBed.inject(HttpClient);
    const ctl = TestBed.inject(HttpTestingController);

    http.get('/api/v1/bookings').subscribe();
    http.get('https://example.org/api/v1/bookings').subscribe();
    await new Promise((r) => setTimeout(r));

    expect(ctl.expectOne('/api/v1/bookings').request.headers.get('Authorization')).toBe(`Bearer ${ACCESS}`);
    expect(ctl.expectOne('https://example.org/api/v1/bookings').request.headers.has('Authorization')).toBe(false);
  });

  it('refreshes a token that is about to expire, once for concurrent calls', async () => {
    await signIn(10); // expires within the 30 s margin
    fetchMock.mockResolvedValueOnce(tokenResponse());

    const [a, b] = await Promise.all([auth.accessToken(), auth.accessToken()]);

    expect(a).toBe(ACCESS);
    expect(b).toBe(ACCESS);
    expect(fetchMock).toHaveBeenCalledTimes(2); // sign-in + one refresh
    expect((fetchMock.mock.calls[1][1].body as URLSearchParams).get('grant_type')).toBe('refresh_token');
  });

  it('signs out locally when the refresh is refused, and on logout', async () => {
    await signIn(10);
    fetchMock.mockResolvedValueOnce({ ok: false });
    expect(await auth.accessToken()).toBeNull();
    expect(auth.isLoggedIn()).toBe(false);

    await signIn();
    auth.logout();
    expect(auth.isLoggedIn()).toBe(false);
    expect(redirects.at(-1)).toContain('/protocol/openid-connect/logout?');
    expect(redirects.at(-1)).toContain('id_token_hint=i1');
  });
});
