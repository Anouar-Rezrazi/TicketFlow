import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'tf-not-found',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="empty empty--page">
      <p class="eyebrow">404</p>
      <h1>This page does not exist</h1>
      <p>The link may be outdated, or the address mistyped.</p>
      <a class="btn btn--primary" routerLink="/events">Browse events</a>
    </div>
  `,
})
export class NotFound {}
