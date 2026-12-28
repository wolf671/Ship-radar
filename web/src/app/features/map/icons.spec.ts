import { describe, expect, it } from 'vitest';
import { SIGNAL_TYPES } from '../../shared/signals';
import { distanceIcon, SHIP } from './icons';

describe('distanceIcon', () => {
  const at = ({ width, data }: ReturnType<typeof distanceIcon>, x: number, y: number) =>
    data[(y * width + x) * 4 + 3];

  it('draws an arrow that points up, with a notch at the back', () => {
    const icon = distanceIcon(SHIP);
    expect(icon.data).toHaveLength(icon.width * icon.height * 4);
    // MapLibre fills where the value is above 3/4
    const inside = (x: number, y: number) => at(icon, x, y) > 191;
    expect(inside(24, 20)).toBe(true);
    expect(inside(24, 40)).toBe(false);
    expect(inside(14, 38)).toBe(true);
    expect(inside(12, 10)).toBe(false);
  });

  it('has a shape for every kind of signal', () => {
    const icons = SIGNAL_TYPES.map(({ shape }) => distanceIcon(shape).data.join());
    expect(new Set(icons).size).toBe(SIGNAL_TYPES.length);
  });
});
