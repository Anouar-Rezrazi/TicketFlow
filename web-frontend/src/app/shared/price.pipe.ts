import { formatCurrency, getCurrencySymbol } from '@angular/common';
import { inject, LOCALE_ID, Pipe, PipeTransform } from '@angular/core';
import { APP_CONFIG } from '../core/api/api-config';

/** Formats an amount in the app currency; 0 reads as "Free". */
@Pipe({ name: 'price' })
export class PricePipe implements PipeTransform {
  private readonly locale = inject(LOCALE_ID);
  private readonly currency = inject(APP_CONFIG).currency;

  transform(amount: number | null | undefined, freeLabel = 'Free'): string {
    if (amount === null || amount === undefined) {
      return '';
    }
    if (amount === 0) {
      return freeLabel;
    }
    return formatCurrency(amount, this.locale, getCurrencySymbol(this.currency, 'narrow', this.locale), this.currency);
  }
}
