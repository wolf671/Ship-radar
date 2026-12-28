import { describe, expect, it } from 'vitest';
import { SystemStatus } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { MapColors } from '../../core/theme/theme-service';
import { riskColor, riskIcon } from '../../shared/risk-colors';
import { mapVessel, update } from '../../testing/fakes';
import { riskPaint, trackFeatures, vesselFeatures } from './map-layers';
import { BALTIC, INDIA, startRegion } from './regions';
import { filterVessels } from './vessel-filter';

function vessel(changes: Partial<LiveVessel>): LiveVessel {
  return { ...update(1), name: null, lengthM: null, ...changes };
}

const COLORS = { riskHigh: 'h', riskMedium: 'm', riskLow: 'l', riskUnknown: 'u' } as MapColors;
const EXPRESSION: unknown[] = riskPaint(COLORS);

describe('map', () => {
  it.each([
    ['LOW', 'l'],
    ['MEDIUM', 'm'],
    ['HIGH', 'h'],
  ] as const)('%s risk has its colour, on the map too', (level, color) => {
    expect(riskColor(level)).toBe(`var(--risk-${level.toLowerCase()})`);
    expect(EXPRESSION[EXPRESSION.indexOf(level) + 1]).toBe(color);
  });

  it('is grey without a score', () => {
    expect(riskColor(null)).toBe('var(--risk-unknown)');
    expect(EXPRESSION[EXPRESSION.length - 1]).toBe('u');
  });

  it('has a different icon for every level', () => {
    expect(new Set((['LOW', 'MEDIUM', 'HIGH', null] as const).map(riskIcon)).size).toBe(4);
  });

  it('draws an arrow only for a ship that moves and has a course', () => {
    const moving = (changes: Partial<LiveVessel>) =>
      vesselFeatures([vessel(changes)]).features[0].properties!['moving'] as boolean;
    expect(moving({ sog: 12, cog: 0 })).toBe(true);
    expect(moving({ sog: 0.2 })).toBe(false);
    expect(moving({ sog: null })).toBe(false);
    expect(moving({ cog: null })).toBe(false);
  });

  it('puts longitude first and passes on what the layers read', () => {
    const [feature] = vesselFeatures([mapVessel(7)])
      .features;
    expect(feature.geometry.coordinates).toEqual([65, 5]);
    expect(feature.properties).toEqual({
      mmsi: 7,
      lengthM: 200,
      riskLevel: null,
      riskScore: null,
      cog: 80,
      moving: true,
      label: 'SHIP 7\nUNKNOWN',
    });
  });

  it('extends the track to where its own vessel is now', () => {
    const track = {
      type: 'Feature' as const,
      geometry: { type: 'LineString' as const, coordinates: [[1, 1], [2, 2]] as [number, number][] },
      properties: { mmsi: 1, times: [], speeds: [], dataOrigin: null },
    };
    const line = (v: LiveVessel) => trackFeatures(track, v).features[0].geometry.coordinates;
    expect(line(vessel({ lon: 3, lat: 3 }))).toEqual([[1, 1], [2, 2], [3, 3]]);
    expect(line(vessel({ mmsi: 2 }))).toEqual([[1, 1], [2, 2]]);
    expect(trackFeatures({ ...track, geometry: null }, undefined).features).toEqual([]);
  });

  it('filters by risk and origin together', () => {
    const vessels = [
      vessel({ mmsi: 1, riskLevel: 'HIGH', dataOrigin: 'SIMULATED' }),
      vessel({ mmsi: 2, riskLevel: 'HIGH', dataOrigin: 'LIVE_DIGITRAFFIC' }),
      vessel({ mmsi: 3, riskLevel: null, dataOrigin: 'SIMULATED' }),
    ];
    const ids = (filter: Parameters<typeof filterVessels>[1]) =>
      filterVessels(vessels, filter).map((v) => v.mmsi);
    expect(ids({ risk: [], origins: [] })).toEqual([1, 2, 3]);
    expect(ids({ risk: ['HIGH'], origins: ['SIMULATED'] })).toEqual([1]);
    expect(ids({ risk: ['UNKNOWN'], origins: [] })).toEqual([3]);
  });

  it('starts in the Baltic only when Digitraffic is the only source of ships', () => {
    const status = (demoMode: string, ...names: string[]) =>
      ({
        demoMode,
        providers: names.map((name) => ({ name, healthy: name !== 'openwaters' })),
      }) as SystemStatus;
    expect(startRegion(status('auto', 'digitraffic'))).toBe(BALTIC);
    // Open Waters AIS is off without a contact address
    expect(startRegion(status('auto', 'digitraffic', 'openwaters'))).toBe(BALTIC);
    expect(startRegion(status('live', 'digitraffic', 'simulator'))).toBe(INDIA);
    expect(startRegion(status('offline'))).toBe(INDIA);
    expect(startRegion(null)).toBe(INDIA);
  });
});
