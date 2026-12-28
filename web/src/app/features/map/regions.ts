import type { LngLatBoundsLike } from 'maplibre-gl';
import { SystemStatus } from '../../core/api/models';

export interface Region {
  id: string;
  name: string;
  /** west, south, east, north */
  bounds: [number, number, number, number];
}

export const BALTIC: Region = { id: 'BALTIC', name: 'Baltic view', bounds: [15, 53.5, 31, 66] };
export const INDIA: Region = { id: 'INDIA', name: 'India view', bounds: [32, -2, 105, 31] };
export const REGIONS = [BALTIC, INDIA];

/** Where the map should look: a region, or one vessel. */
export type Viewport = { bounds: LngLatBoundsLike } | { center: [number, number]; zoom: number };

/** Where the map starts: in the Baltic when Digitraffic is the only source that sends ships, otherwise around India. */
export function startRegion(status: SystemStatus | null): Region {
  if (!status || status.demoMode === 'offline') return INDIA;
  const active = status.providers.filter((p) => p.healthy || p.name === 'digitraffic');
  return active.length > 0 && active.every((p) => p.name === 'digitraffic') ? BALTIC : INDIA;
}
