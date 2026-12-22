import { InjectionToken } from '@angular/core';

/**
 * Every call goes through the API gateway, under the same origin as the app:
 * `ng serve` proxies /api to the gateway (proxy.conf.json), nginx does it in Docker.
 * No secret ever belongs here: this file ships to the browser.
 */
export interface AppConfig {
  apiBase: string;
  /** ISO 4217 code used to display event prices (the API sends amounts only). */
  currency: string;
  /** Keycloak realm (OpenID Connect issuer) and the public client of this app. */
  auth: { issuer: string; clientId: string };
}

export const APP_CONFIG = new InjectionToken<AppConfig>('APP_CONFIG', {
  providedIn: 'root',
  factory: () => ({
    apiBase: '/api/v1',
    currency: 'EUR',
    auth: { issuer: 'http://localhost:8180/realms/ticketflow', clientId: 'ticketflow-web' },
  }),
});
