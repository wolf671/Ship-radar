import { describe, expect, it } from 'vitest';
import { LiveVessel, mergeVessels } from '../../core/api/vessel-store';
import { riskColor } from '../../shared/risk-colors';
import { summary, update } from '../../testing/fakes';
import { trackFeatures, VESSEL_COLOR, vesselFeatures } from './map-layers';
import { BALTIC, busiestRegion, INDIA } from './regions';
import { filterVessels } from './vessel-filter';

function vessel(changes: Partial<LiveVessel>): LiveVessel {
  return { ...update(1), name: null, lengthM: null, ...changes };
}

const EXPRESSION: unknown[] = VESSEL_COLOR;

describe('map', () => {
  it.each([
    ['LOW', '#2e7d32'],
    ['MEDIUM', '#f9a825'],
    ['HIGH', '#c62828'],
  ] as const)('%s risk has its colour, on the map too', (level, color) => {
    expect(riskColor(level)).toBe(color);
    expect(EXPRESSION[EXPRESSION.indexOf(level) + 1]).toBe(color);
  });

  it('is grey without a score', () => {
    expect(riskColor(null)).toBe('#757575');
    expect(EXPRESSION[EXPRESSION.length - 1]).toBe('#757575');
  });

  it('puts longitude first and passes on what the layers read', () => {
    const [feature] = vesselFeatures(mergeVessels({ items: [summary(7)], requestedAt: 0 }, new Map()))
      .features;
    expect(feature.geometry.coordinates).toEqual([65, 5]);
    expect(feature.properties).toEqual({ mmsi: 7, lengthM: 200, riskLevel: null, riskScore: null });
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

  it('starts where most vessels are', () => {
    const baltic = vessel({ lat: 60, lon: 25 });
    expect(busiestRegion([baltic, baltic, vessel({})])).toBe(BALTIC);
    expect(busiestRegion([])).toBe(INDIA);
  });
});
