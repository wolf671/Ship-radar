import { DataSourceStatus, Signal, SignalType } from '../core/api/models';
import { ServiceState } from '../core/api/system-status-store';

export type Point = [x: number, y: number];

/** The shape tells the kinds apart where the colour alone would not. Its points lie in a square of 24 by 24. */
export interface SignalKind {
  type: SignalType;
  label: string;
  icon: string;
  color: string;
  shape: Point[];
}

export const SIGNAL_TYPES: SignalKind[] = [
  {
    type: 'CHOKEPOINT',
    label: 'Chokepoints',
    icon: 'icon-strait',
    color: 'var(--signal-chokepoint)',
    // Diamond
    shape: [
      [12, 2],
      [22, 12],
      [12, 22],
      [2, 12],
    ],
  },
  {
    type: 'CONGESTION',
    label: 'Congestion',
    icon: 'pi pi-hourglass',
    color: 'var(--signal-congestion)',
    // Square
    shape: [
      [4, 4],
      [20, 4],
      [20, 20],
      [4, 20],
    ],
  },
  {
    type: 'WEATHER',
    label: 'Weather',
    icon: 'pi pi-cloud',
    color: 'var(--signal-weather)',
    // Triangle that points down
    shape: [
      [2, 4],
      [22, 4],
      [12, 21],
    ],
  },
  {
    type: 'DISASTER',
    label: 'Disasters',
    icon: 'pi pi-bolt',
    color: 'var(--signal-disaster)',
    // Cross
    shape: [
      [9, 2],
      [15, 2],
      [15, 9],
      [22, 9],
      [22, 15],
      [15, 15],
      [15, 22],
      [9, 22],
      [9, 15],
      [2, 15],
      [2, 9],
      [9, 9],
    ],
  },
  {
    type: 'NEWS',
    label: 'News',
    icon: 'pi pi-megaphone',
    color: 'var(--signal-news)',
    // Hexagon
    shape: [
      [7, 3],
      [17, 3],
      [22, 12],
      [17, 21],
      [7, 21],
      [2, 12],
    ],
  },
];

/** The shape for the CSS property clip-path. */
export function clipPath(shape: Point[]): string {
  const percent = (n: number) => `${((100 * n) / 24).toFixed(1)}%`;
  return `polygon(${shape.map(([x, y]) => `${percent(x)} ${percent(y)}`).join(', ')})`;
}

/** Sources whose data is in these signals. Made-up data credits nobody. */
export function creditedSources(signals: Signal[]): string[] {
  const credited = signals.filter(
    ({ source, dataOrigin }) =>
      dataOrigin !== 'SYNTHETIC' && (source !== 'ais' || dataOrigin.startsWith('LIVE_')),
  );
  const names = credited.map(({ source, dataOrigin }) =>
    source === 'ais' && dataOrigin === 'LIVE_OTHER' ? 'ais-openwaters' : source,
  );
  return [...new Set(names)].sort();
}

const HEARD_BY: Record<string, string> = {
  aishub: 'AISHub',
  barentswatch: 'BarentsWatch',
  digitraffic: 'Digitraffic',
  station: 'Volunteers of Open Waters',
  udp: 'Volunteers of Open Waters',
};

/** Who received a position. A name that we do not know yet is shown as it is. */
export function heardBy(source: string): string {
  return HEARD_BY[source] ?? source;
}

/** Down after an error until the next success. */
export function sourceState(status: DataSourceStatus): ServiceState {
  const success = status.lastSuccessAt ? Date.parse(status.lastSuccessAt) : 0;
  const error = status.lastErrorAt ? Date.parse(status.lastErrorAt) : 0;
  return error > success ? 'down' : success ? 'up' : 'unknown';
}
