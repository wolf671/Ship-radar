import { DataOrigin, RiskLevel } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';

export type RiskChoice = RiskLevel | 'UNKNOWN';

export interface VesselFilter {
  risk: RiskChoice[];
  origins: DataOrigin[];
}

/** An empty list means no filter. */
export function filterVessels(vessels: LiveVessel[], filter: VesselFilter): LiveVessel[] {
  return vessels.filter(
    (v) =>
      (filter.risk.length === 0 || filter.risk.includes(v.riskLevel ?? 'UNKNOWN')) &&
      (filter.origins.length === 0 || filter.origins.includes(v.dataOrigin)),
  );
}
