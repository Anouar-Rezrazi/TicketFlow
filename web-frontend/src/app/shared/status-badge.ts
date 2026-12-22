import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { BookingStatus, EventStatus } from '../core/api/models';

type Tone = 'ok' | 'warn' | 'bad' | 'muted' | 'info';

const LABELS: Record<EventStatus | BookingStatus, { label: string; tone: Tone }> = {
  DRAFT: { label: 'Draft', tone: 'muted' },
  PUBLISHED: { label: 'On sale', tone: 'ok' },
  CLOSED: { label: 'Closed', tone: 'bad' },
  PENDING: { label: 'Awaiting payment', tone: 'warn' },
  CONFIRMED: { label: 'Confirmed', tone: 'ok' },
  CANCELLED: { label: 'Cancelled', tone: 'bad' },
  EXPIRED: { label: 'Expired', tone: 'muted' },
};

/** Status pill. The text always carries the meaning; color only reinforces it. */
@Component({
  selector: 'tf-status-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="badge" [attr.data-tone]="entry().tone">{{ entry().label }}</span>`,
})
export class StatusBadge {
  readonly status = input.required<EventStatus | BookingStatus>();
  protected readonly entry = computed(() => LABELS[this.status()] ?? { label: this.status(), tone: 'info' as Tone });
}
