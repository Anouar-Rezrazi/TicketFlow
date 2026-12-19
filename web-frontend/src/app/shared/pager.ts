import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/** Previous/next navigation for a paginated list. Hidden when everything fits on one page. */
@Component({
  selector: 'tf-pager',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (totalPages() > 1) {
      <nav class="pager" aria-label="Pages">
        <button type="button" class="btn btn--ghost" [disabled]="page() <= 0" (click)="pageChange.emit(page() - 1)">
          Previous
        </button>
        <span aria-live="polite">Page {{ page() + 1 }} of {{ totalPages() }}</span>
        <button type="button" class="btn btn--ghost" [disabled]="page() + 1 >= totalPages()" (click)="pageChange.emit(page() + 1)">
          Next
        </button>
      </nav>
    }
  `,
})
export class Pager {
  /** Zero-based, like the API. */
  readonly page = input.required<number>();
  readonly totalPages = input.required<number>();
  readonly pageChange = output<number>();
}
