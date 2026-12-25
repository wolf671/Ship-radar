import type { LngLatBoundsLike } from 'maplibre-gl';
import { LiveVessel } from '../../core/api/vessel-store';

export interface Region {
  name: string;
  /** west, south, east, north */
  bounds: [number, number, number, number];
}

export const BALTIC: Region = { name: 'Baltic live', bounds: [15, 53.5, 31, 66] };
export const INDIA: Region = { name: 'India demo', bounds: [32, -2, 105, 31] };
export const REGIONS = [BALTIC, INDIA];

/** Where the map should look: a region, or one vessel. */
export type Viewport = { bounds: LngLatBoundsLike } | { center: [number, number]; zoom: number };

function inside({ lat, lon }: LiveVessel, [west, south, east, north]: Region['bounds']): boolean {
  return lon >= west && lon <= east && lat >= south && lat <= north;
}

/** The region with the most vessels. */
export function busiestRegion(vessels: LiveVessel[]): Region {
  const count = (region: Region) => vessels.filter((v) => inside(v, region.bounds)).length;
  return count(BALTIC) > count(INDIA) ? BALTIC : INDIA;
}
