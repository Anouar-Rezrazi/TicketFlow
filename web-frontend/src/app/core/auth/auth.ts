import { computed, inject, Injectable, signal } from '@angular/core';
import { APP_CONFIG } from '../api/api-config';
import { readSessionStored, writeSessionStored } from '../storage';
import { codeChallenge, randomString } from './pkce';

export type Role = 'CUSTOMER' | 'ORGANIZER' | 'ADMIN';

/** What the app reads from the Keycloak access token. */
export interface AccessClaims {
  sub: string;
  preferred_username?: string;
  name?: string;
  email?: string;
  realm_access?: { roles?: string[] };
}

interface Tokens {
  accessToken: string;
  refreshToken: string | null;
  idToken: string | null;
  /** Epoch milliseconds. */
  expiresAt: number;
}

interface PendingLogin {
  state: string;
  verifier: string;
  returnUrl: string;
}

/** Tokens live in sessionStorage: they survive a reload but not closing the tab. */
const TOKENS_KEY = 'ticketflow.auth.tokens';
/** What the app must remember across the redirect to Keycloak and back. */
const PENDING_KEY = 'ticketflow.auth.pending';
/** Refresh the access token this long before it expires. */
const EXPIRY_MARGIN_MS = 30_000;

/**
 * Sign-in with Keycloak (OpenID Connect, authorization code + PKCE, public client).
 *
 * The browser goes to Keycloak's login page and comes back to /auth/callback with a one-time
 * code, which is exchanged for tokens. No client secret exists in the app. The access token is
 * sent to the API gateway by `authInterceptor`; the services check it again themselves.
 */
@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly config = inject(APP_CONFIG).auth;
  private readonly tokens = signal<Tokens | null>(loadTokens());
  private refreshing: Promise<string | null> | null = null;

  readonly claims = computed(() => {
    const t = this.tokens();
    return t ? decodeClaims(t.accessToken) : null;
  });
  readonly isLoggedIn = computed(() => this.tokens() !== null);
  readonly roles = computed(() => this.claims()?.realm_access?.roles ?? []);
  readonly displayName = computed(() => {
    const c = this.claims();
    return c ? c.name?.trim() || c.preferred_username || c.email || null : null;
  });

  /**
   * The highest role of the signed-in user, for display. An organiser or an admin usually has
   * CUSTOMER too (it is Keycloak's default role), so only the highest one is shown.
   */
  readonly mainRole = computed<Role | null>(() => {
    const mine = this.roles();
    return (['ADMIN', 'ORGANIZER', 'CUSTOMER'] as const).find((r) => mine.includes(r)) ?? null;
  });

  hasAnyRole(...roles: Role[]): boolean {
    const mine = this.roles();
    return roles.some((r) => mine.includes(r));
  }

  /** Sends the browser to the Keycloak login page; it comes back to `returnUrl` once signed in. */
  login(returnUrl = this.currentUrl()): Promise<void> {
    return this.startFlow('auth', returnUrl);
  }

  /** Same as {@link login}, but opens Keycloak's sign-up form (new accounts are customers). */
  register(returnUrl = this.currentUrl()): Promise<void> {
    return this.startFlow('registrations', returnUrl);
  }

  /**
   * Handles the redirect back from Keycloak: checks the state, redeems the code.
   * @returns the in-app URL to go back to
   */
  async completeLogin(params: URLSearchParams): Promise<string> {
    const pending = readPending();
    writeSessionStored(PENDING_KEY, null); // single use, whatever happens next
    const error = params.get('error');
    if (error) {
      throw new Error(params.get('error_description') ?? error);
    }
    const code = params.get('code');
    if (!pending || !code || params.get('state') !== pending.state) {
      throw new Error('This sign-in link is invalid or was already used. Please sign in again.');
    }
    await this.requestTokens({
      grant_type: 'authorization_code',
      code,
      redirect_uri: this.redirectUri(),
      code_verifier: pending.verifier,
    });
    return pending.returnUrl;
  }

  /**
   * A valid access token, refreshed if it is about to expire, or null when signed out
   * (or when the Keycloak session ended: the user is then signed out locally).
   */
  accessToken(): Promise<string | null> {
    const t = this.tokens();
    if (!t) {
      return Promise.resolve(null);
    }
    if (t.expiresAt - EXPIRY_MARGIN_MS > Date.now()) {
      return Promise.resolve(t.accessToken);
    }
    if (!t.refreshToken) {
      this.clear();
      return Promise.resolve(null);
    }
    // Several requests may need a refresh at once: share one refresh call.
    this.refreshing ??= this.requestTokens({ grant_type: 'refresh_token', refresh_token: t.refreshToken })
      .then((fresh) => fresh.accessToken)
      .catch(() => {
        this.clear();
        return null;
      })
      .finally(() => (this.refreshing = null));
    return this.refreshing;
  }

  /** Forgets the tokens here and ends the Keycloak session, then comes back to the catalogue. */
  logout(): void {
    const idToken = this.tokens()?.idToken;
    this.clear();
    const params = new URLSearchParams({
      client_id: this.config.clientId,
      post_logout_redirect_uri: `${location.origin}/events`,
    });
    if (idToken) {
      params.set('id_token_hint', idToken);
    }
    this.redirect(`${this.endpoint('logout')}?${params}`);
  }

  /** Signs out locally only (for example when the API says the token is no longer valid). */
  clear(): void {
    this.tokens.set(null);
    writeSessionStored(TOKENS_KEY, null);
  }

  /** Full-page navigation; a method so tests can intercept it. */
  protected redirect(url: string): void {
    location.assign(url);
  }

  private async startFlow(endpoint: 'auth' | 'registrations', returnUrl: string): Promise<void> {
    const pending: PendingLogin = { state: randomString(), verifier: randomString(48), returnUrl };
    writeSessionStored(PENDING_KEY, JSON.stringify(pending));
    const params = new URLSearchParams({
      client_id: this.config.clientId,
      redirect_uri: this.redirectUri(),
      response_type: 'code',
      scope: 'openid',
      state: pending.state,
      code_challenge: await codeChallenge(pending.verifier),
      code_challenge_method: 'S256',
    });
    this.redirect(`${this.endpoint(endpoint)}?${params}`);
  }

  private async requestTokens(form: Record<string, string>): Promise<Tokens> {
    const response = await fetch(this.endpoint('token'), {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ client_id: this.config.clientId, ...form }),
    });
    if (!response.ok) {
      throw new Error('Keycloak refused the sign-in. Please sign in again.');
    }
    const body = (await response.json()) as {
      access_token: string;
      refresh_token?: string;
      id_token?: string;
      expires_in: number;
    };
    const tokens: Tokens = {
      accessToken: body.access_token,
      refreshToken: body.refresh_token ?? null,
      idToken: body.id_token ?? this.tokens()?.idToken ?? null,
      expiresAt: Date.now() + body.expires_in * 1000,
    };
    this.tokens.set(tokens);
    writeSessionStored(TOKENS_KEY, JSON.stringify(tokens));
    return tokens;
  }

  private endpoint(name: 'auth' | 'registrations' | 'token' | 'logout'): string {
    return `${this.config.issuer}/protocol/openid-connect/${name}`;
  }

  private redirectUri(): string {
    return `${location.origin}/auth/callback`;
  }

  private currentUrl(): string {
    return location.pathname + location.search;
  }
}

/** Reads the token payload for display and navigation only; the server verifies the signature. */
function decodeClaims(jwt: string): AccessClaims | null {
  try {
    const payload = jwt.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const json = decodeURIComponent(
      [...atob(payload)].map((c) => '%' + c.charCodeAt(0).toString(16).padStart(2, '0')).join(''),
    );
    return JSON.parse(json) as AccessClaims;
  } catch {
    return null;
  }
}

function loadTokens(): Tokens | null {
  try {
    const parsed = JSON.parse(readSessionStored(TOKENS_KEY) ?? 'null') as Tokens | null;
    return parsed?.accessToken ? parsed : null;
  } catch {
    return null;
  }
}

function readPending(): PendingLogin | null {
  try {
    return JSON.parse(readSessionStored(PENDING_KEY) ?? 'null') as PendingLogin | null;
  } catch {
    return null;
  }
}
