import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'tf-forbidden',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="empty empty--page">
      <p class="eyebrow">403</p>
      <h1>This page is for organisers</h1>
      <p>Your account does not have the organiser or administrator role.</p>
      <a class="btn btn--primary" routerLink="/events">Browse events</a>
    </div>
  `,
})
export class Forbidden {}
