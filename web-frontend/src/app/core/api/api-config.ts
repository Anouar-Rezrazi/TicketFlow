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
}

export const APP_CONFIG = new InjectionToken<AppConfig>('APP_CONFIG', {
  providedIn: 'root',
  factory: () => ({ apiBase: '/api/v1', currency: 'EUR' }),
});
