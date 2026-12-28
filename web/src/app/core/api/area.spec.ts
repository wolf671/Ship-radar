import { describe, expect, it } from 'vitest';
import { Area, areaOf, contains, covers, pad, WORLD } from './area';

describe('area', () => {
  it('adds half of the size on every side, within the world', () => {
    expect(pad([60, 10, 80, 20])).toEqual([50, 5, 90, 25]);
    expect(pad([60, 70, 80, 90])).toEqual([50, 60, 90, 90]);
    expect(pad([-150, 0, 100, 40])).toEqual([-180, -20, 180, 60]);
    expect(pad(WORLD)).toEqual(WORLD);
  });

  it('works across the 180 degree meridian', () => {
    const pacific = areaOf(170, -10, 200, 10);
    expect(pacific).toEqual([170, -10, -160, 10]);
    expect([175, -170, 0].map((lon) => contains(pacific, 0, lon))).toEqual([true, true, false]);
    expect(pad(pacific)).toEqual([155, -20, -145, 20]);
  });

  it('knows whether a view needs a new request', () => {
    const loaded: Area = [50, 5, 90, 25];
    expect(covers(loaded, [60, 10, 80, 20])).toBe(true);
    expect(covers(loaded, [60, 10, 95, 20])).toBe(false);
    expect(covers(loaded, WORLD)).toBe(false);
    expect(covers(WORLD, loaded)).toBe(true);
    // Both corners are inside, but the rest is the other way round the world
    expect(covers(loaded, [80, 10, 60, 20])).toBe(false);
  });
});
