import { describe, expect, it } from 'vitest';
import { KnotsPipe } from './knots-pipe';
import { RelativeTimePipe } from './relative-time-pipe';

describe('pipes', () => {
  it.each([
    [12.34, '12.3 kn'],
    [0, '0.0 kn'],
    [null, '–'],
  ])('knots: %s', (speed, text) => expect(new KnotsPipe().transform(speed)).toBe(text));

  it.each([
    ['2026-12-25T11:57:00Z', '3 minutes ago'],
    ['2026-12-25T12:00:00Z', 'now'],
    ['2026-12-25T14:00:00Z', 'in 2 hours'],
    ['2026-12-23T12:00:00Z', '2 days ago'],
    [null, '–'],
  ])('relativeTime: %s', (time, text) =>
    expect(new RelativeTimePipe().transform(time, Date.parse('2026-12-25T12:00:00Z'))).toBe(text),
  );
});
