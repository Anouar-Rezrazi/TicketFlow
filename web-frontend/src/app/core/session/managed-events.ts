import { Injectable, signal } from '@angular/core';
import { readStored, writeStored } from '../storage';

const STORAGE_KEY = 'ticketflow.managedEventIds';

/**
 * Ids of events managed from this browser.
 *
 * The public GET /api/v1/events only returns PUBLISHED events, and event-service has no
 * back-office listing yet, so drafts and closed events would vanish from the admin page.
 * Remembering the ids we created or opened keeps them reachable until an admin listing
 * endpoint exists.
 */
@Injectable({ providedIn: 'root' })
export class ManagedEvents {
  private readonly _ids = signal<number[]>(load());
  readonly ids = this._ids.asReadonly();

  add(id: number): void {
    if (!this._ids().includes(id)) {
      this.save([id, ...this._ids()]);
    }
  }

  remove(id: number): void {
    this.save(this._ids().filter((existing) => existing !== id));
  }

  private save(ids: number[]): void {
    this._ids.set(ids);
    writeStored(STORAGE_KEY, JSON.stringify(ids));
  }
}

function load(): number[] {
  try {
    const parsed: unknown = JSON.parse(readStored(STORAGE_KEY) ?? '[]');
    return Array.isArray(parsed) ? parsed.filter((v): v is number => Number.isInteger(v) && v > 0) : [];
  } catch {
    return [];
  }
}
