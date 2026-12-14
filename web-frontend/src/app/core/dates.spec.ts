import { safeReturnUrl } from '../features/profile/profile';
import { fromLocalInput, toLocalInput } from './dates';

describe('datetime-local conversion', () => {
  it('round-trips an instant through the local input format', () => {
    const iso = '2027-03-14T18:30:00.000Z';
    expect(fromLocalInput(toLocalInput(iso))).toBe(iso);
  });

  it('rejects empty or invalid values', () => {
    expect(fromLocalInput('')).toBeNull();
    expect(fromLocalInput('not a date')).toBeNull();
    expect(toLocalInput('nope')).toBe('');
  });
});

describe('safeReturnUrl', () => {
  it('only follows in-app paths', () => {
    expect(safeReturnUrl('/events/3')).toBe('/events/3');
    expect(safeReturnUrl('https://evil.example')).toBeNull();
    expect(safeReturnUrl('//evil.example')).toBeNull();
    expect(safeReturnUrl('/\\evil.example')).toBeNull();
    expect(safeReturnUrl(undefined)).toBeNull();
  });
});
