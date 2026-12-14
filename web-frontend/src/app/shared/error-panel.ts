import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ApiError } from '../core/api/api-error';

/** Explains a failed request and, when it makes sense, offers to retry it. */
@Component({
  selector: 'tf-error-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="notice" [attr.data-tone]="error().kind === 'unavailable' || error().kind === 'offline' ? 'warn' : 'bad'" role="alert">
      <div class="notice__body">
        <p class="notice__title">{{ error().title }}</p>
        <p>{{ error().message }}</p>
      </div>
      @if (retryable()) {
        <button type="button" class="btn btn--ghost" (click)="retry.emit()">Try again</button>
      }
    </div>
  `,
})
export class ErrorPanel {
  readonly error = input.required<ApiError>();
  readonly retryable = input(true);
  readonly retry = output<void>();
}
