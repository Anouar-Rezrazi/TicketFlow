import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Auth } from '../core/auth/auth';
import { Loading } from '../shared/loading';

/** Keycloak sends the browser back here after sign-in, with a one-time code to redeem. */
@Component({
  selector: 'tf-auth-callback',
  imports: [Loading],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error(); as message) {
      <div class="empty empty--page">
        <h1>Sign-in did not complete</h1>
        <p>{{ message }}</p>
        <button type="button" class="btn btn--primary" (click)="retry()">Sign in again</button>
      </div>
    } @else {
      <tf-loading label="Signing you in…" />
    }
  `,
})
export class AuthCallback {
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.auth
      .completeLogin(new URLSearchParams(location.search))
      .then((returnUrl) => this.router.navigateByUrl(safeReturnUrl(returnUrl), { replaceUrl: true }))
      .catch((err: unknown) => this.error.set(err instanceof Error ? err.message : 'Unexpected error.'));
  }

  protected retry(): void {
    void this.auth.login('/events');
  }
}

/** Only in-app paths: a crafted return URL must not send the user to another site. */
function safeReturnUrl(url: string): string {
  return url.startsWith('/') && !url.startsWith('//') && !url.startsWith('/auth/') ? url : '/events';
}
