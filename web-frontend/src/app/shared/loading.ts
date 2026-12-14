import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** Accessible loading indicator: announced once by screen readers, quiet visually. */
@Component({
  selector: 'tf-loading',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="loading" role="status" aria-live="polite">
      <span class="loading__dot" aria-hidden="true"></span>
      <span>{{ label() }}</span>
    </div>
  `,
})
export class Loading {
  readonly label = input('Loading…');
}
