import type { Point } from '../../shared/signals';

/** Points along the course: up is north. Drawn in a square of 24 by 24. */
export const SHIP: Point[] = [
  [12, 2],
  [19, 21],
  [12, 17],
  [5, 21],
];

const SCALE = 2;
const SIZE = 24 * SCALE;
/** MapLibre finds the edge where the value is 3/4, and expects it to fade over 8 pixels. */
const EDGE = 0.75;
const FADE = 8;

/**
 * An icon that MapLibre can colour and outline: each pixel holds the distance to the edge of the shape. Calculated here,
 * so the map needs no image files and works offline.
 */
export function distanceIcon(shape: Point[]) {
  const points = shape.map(([x, y]): Point => [x * SCALE, y * SCALE]);
  const data = new Uint8Array(SIZE * SIZE * 4);
  for (let y = 0; y < SIZE; y++) {
    for (let x = 0; x < SIZE; x++) {
      const value = 255 * (EDGE - distance(x + 0.5, y + 0.5, points) / FADE);
      data[(y * SIZE + x) * 4 + 3] = Math.min(255, Math.max(0, Math.round(value)));
    }
  }
  return { width: SIZE, height: SIZE, data };
}
export const ICON_OPTIONS = { sdf: true, pixelRatio: SCALE };

/** To the nearest edge, negative inside. */
function distance(x: number, y: number, points: Point[]): number {
  let nearest = Infinity;
  let inside = false;
  points.forEach(([ax, ay], i) => {
    const [bx, by] = points[(i + 1) % points.length];
    const t = ((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / ((bx - ax) ** 2 + (by - ay) ** 2);
    const at = Math.min(1, Math.max(0, t));
    nearest = Math.min(nearest, Math.hypot(x - ax - at * (bx - ax), y - ay - at * (by - ay)));
    if (ay > y !== by > y && x < ((bx - ax) * (y - ay)) / (by - ay) + ax) inside = !inside;
  });
  return inside ? -nearest : nearest;
}
