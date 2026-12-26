import { CongestionDay, DataOrigin, DelayGroup, OriginMix, PortRisk } from '../../core/api/models';
import { RISK_COLORS } from '../../shared/risk-colors';
import { ORIGIN_LABELS } from '../../shared/ui/origin-badge';
import { ChartData } from './chart-card';

const TEXT = 'var(--mat-sys-on-surface)';
const MUTED = 'var(--mat-sys-on-surface-variant)';
const LINE = 'var(--mat-sys-outline-variant)';
const SURFACE = 'var(--mat-sys-surface)';
const MARK = 'var(--mat-sys-primary)';
const MAX_BARS = 12;
const COUNTRIES = new Intl.DisplayNames(['en'], { type: 'region' });

const BASE = {
  animation: false,
  useUTC: true,
  textStyle: { fontFamily: 'Segoe UI, system-ui, sans-serif', color: TEXT },
  tooltip: {
    backgroundColor: 'var(--mat-sys-surface-container-high)',
    borderColor: LINE,
    textStyle: { color: TEXT },
    confine: true,
  },
};
const VALUE_AXIS = {
  type: 'value',
  axisLabel: { color: MUTED },
  splitLine: { lineStyle: { color: LINE } },
};
// Names from top to bottom. A click on a name works like one on its bar
const nameAxis = (names: string[]) => ({
  type: 'category',
  data: names,
  inverse: true,
  triggerEvent: true,
  axisLine: { show: false },
  axisTick: { show: false },
  axisLabel: { color: TEXT, width: 170, overflow: 'break' },
});

/** "SIMULATED", or with numbers when it is a mix: "LIVE 20, SIMULATED 1". */
export function originText(mix: OriginMix): string {
  const counts = new Map<string, number>();
  for (const [origin, n] of Object.entries(mix)) {
    const label = ORIGIN_LABELS[origin as DataOrigin];
    counts.set(label, (counts.get(label) ?? 0) + n);
  }
  if (counts.size < 2) return [...counts.keys()].join();
  return [...counts]
    .sort((a, b) => b[1] - a[1])
    .map(([label, n]) => `${label} ${n}`)
    .join(', ');
}

function addUp(mixes: OriginMix[]): OriginMix {
  const sum: OriginMix = {};
  for (const [origin, n] of mixes.flatMap((mix) => Object.entries(mix))) {
    sum[origin as DataOrigin] = (sum[origin as DataOrigin] ?? 0) + n;
  }
  return sum;
}

export function portsChart(all: PortRisk[]): ChartData {
  const ports = all.filter((p) => p.shipsTotal > 0);
  const countries = [...new Set(ports.map((p) => p.country))];
  const levels: [string, keyof typeof RISK_COLORS, (p: PortRisk) => number][] = [
    ['High', 'HIGH', (p) => p.shipsHigh],
    ['Medium', 'MEDIUM', (p) => p.shipsMedium],
    ['Low', 'LOW', (p) => p.shipsTotal - p.shipsHigh - p.shipsMedium],
  ];
  return {
    height: 80 + 32 * ports.length,
    origins: countries
      .map((country) => {
        const mix = addUp(ports.filter((p) => p.country === country).map((p) => p.originMix));
        return `${COUNTRIES.of(country)}: ${originText(mix)}`;
      })
      .join(' · '),
    columns: ['Port', 'Ships', 'High', 'Medium', 'Avg delay (h)', 'Waiting now', 'Origin'],
    rows: ports.map((p) => [
      p.name,
      p.shipsTotal,
      p.shipsHigh,
      p.shipsMedium,
      p.avgDelayHours,
      p.waitingNow,
      originText(p.originMix),
    ]),
    options: {
      ...BASE,
      tooltip: { ...BASE.tooltip, trigger: 'axis', axisPointer: { type: 'shadow' } },
      legend: { top: 0, left: 0, textStyle: { color: TEXT }, selectedMode: false },
      grid: { top: 36, left: 0, right: 16, bottom: 0, containLabel: true },
      xAxis: { ...VALUE_AXIS, minInterval: 1 },
      yAxis: nameAxis(ports.map((p) => p.name)),
      series: levels.map(([name, level, count]) => ({
        name,
        type: 'bar',
        stack: 'ships',
        barMaxWidth: 20,
        cursor: 'pointer',
        emphasis: { disabled: true },
        itemStyle: { color: RISK_COLORS[level], borderColor: SURFACE, borderWidth: 1 },
        data: ports.map(count),
      })),
    },
  };
}

export function delayChart(all: DelayGroup[], kind: DelayGroup['kind']): ChartData {
  const groups = all.filter((g) => g.kind === kind);
  const shown = groups.slice(0, MAX_BARS);
  return {
    height: 40 + 32 * shown.length,
    origins:
      originText(addUp(groups.map((g) => g.originMix))) +
      (groups.length > shown.length ? ` · the ${MAX_BARS} longest of ${groups.length}` : ''),
    columns: ['Name', 'Voyages', 'Avg delay (h)', '90% below (h)', 'Origin'],
    rows: groups.map((g) => [
      g.name,
      g.n,
      g.avgDelayHours,
      g.p90DelayHours,
      originText(g.originMix),
    ]),
    options: {
      ...BASE,
      tooltip: { ...BASE.tooltip, trigger: 'item', valueFormatter: (v: unknown) => `${v} h` },
      grid: { top: 0, left: 0, right: 48, bottom: 0, containLabel: true },
      xAxis: { ...VALUE_AXIS, axisLabel: { color: MUTED, formatter: '{value} h' } },
      yAxis: nameAxis(shown.map((g) => `${g.name} (${g.n})`)),
      series: [
        {
          name: 'Average delay',
          type: 'bar',
          barMaxWidth: 20,
          emphasis: { disabled: true },
          itemStyle: { color: MARK, borderRadius: 2 },
          label: { show: true, position: 'right', color: TEXT },
          data: shown.map((g) => g.avgDelayHours),
        },
      ],
    },
  };
}

/** Counts of waiting ships and of port calls have different sources and scales, so each has its own chart. */
export function trendChart(
  days: CongestionDay[],
  field: 'vesselsWaiting' | 'portwatchCalls',
  name: string,
): ChartData {
  const points = days.filter((d) => d[field] !== null);
  return {
    height: 200,
    origins: originText(addUp(points.map((d) => ({ [d.dataOrigin]: 1 })))),
    columns: ['Day', name, 'Origin'],
    rows: points.map((d) => [d.day, d[field], ORIGIN_LABELS[d.dataOrigin]]),
    options: {
      ...BASE,
      tooltip: { ...BASE.tooltip, trigger: 'axis' },
      grid: { top: 16, left: 0, right: 16, bottom: 0, containLabel: true },
      xAxis: {
        type: 'time',
        minInterval: 24 * 3600 * 1000,
        axisLabel: { color: MUTED, formatter: '{d} {MMM}', hideOverlap: true },
        axisLine: { lineStyle: { color: LINE } },
      },
      yAxis: { ...VALUE_AXIS, minInterval: 1, min: 0 },
      series: [
        {
          name,
          type: 'line',
          symbol: 'circle',
          symbolSize: 8,
          // A line needs two points. With many, the dots only get in the way
          showSymbol: points.length < 10,
          lineStyle: { width: 2, color: MARK },
          itemStyle: { color: MARK, borderColor: SURFACE, borderWidth: 2 },
          emphasis: { disabled: true },
          data: points.map((d) => [d.day, d[field]]),
        },
      ],
    },
  };
}
