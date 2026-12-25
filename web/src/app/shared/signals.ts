import { DataSourceStatus, Signal, SignalType } from '../core/api/models';
import { ServiceState } from '../core/api/system-status-store';

export const SIGNAL_TYPES: { type: SignalType; label: string; color: string }[] = [
  { type: 'CHOKEPOINT', label: 'Chokepoints', color: '#6a1b9a' },
  { type: 'CONGESTION', label: 'Congestion', color: '#c2185b' },
  { type: 'WEATHER', label: 'Weather', color: '#0277bd' },
  { type: 'DISASTER', label: 'Disasters', color: '#bf360c' },
  { type: 'NEWS', label: 'News', color: '#5d4037' },
];

/** Sources whose data is in these signals. Made-up data credits nobody. */
export function creditedSources(signals: Signal[]): string[] {
  const credited = signals.filter(
    ({ source, dataOrigin }) =>
      dataOrigin !== 'SYNTHETIC' && (source !== 'ais' || dataOrigin === 'LIVE_DIGITRAFFIC'),
  );
  return [...new Set(credited.map(({ source }) => source))].sort();
}

/** Down after an error until the next success. */
export function sourceState(status: DataSourceStatus): ServiceState {
  const success = status.lastSuccessAt ? Date.parse(status.lastSuccessAt) : 0;
  const error = status.lastErrorAt ? Date.parse(status.lastErrorAt) : 0;
  return error > success ? 'down' : success ? 'up' : 'unknown';
}
