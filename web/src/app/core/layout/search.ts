import { DataOrigin, Port, VesselSummary } from '../api/models';
import { ABOUT, DASHBOARDS, LISTS, PageLink, PAGES } from './pages';

export interface Hit {
  group: 'Ships' | 'Ports' | 'Pages';
  label: string;
  detail: string;
  icon: string;
  path: string;
  params?: Record<string, string | number>;
  fragment?: string;
  origin?: DataOrigin;
}

const LIMIT = 6;
const ALL_PAGES: PageLink[] = [...PAGES, ...DASHBOARDS, ...LISTS, ABOUT];

/** Ships by name or MMSI, ports by name or code, and pages. A match at the start of a word comes first. */
export function search(text: string, vessels: VesselSummary[], ports: Port[]): Hit[] {
  const query = text.trim().toLowerCase();
  const pages = best(ALL_PAGES, query, (p) => [p.label], LIMIT).map(
    ({ label, hint, icon, path, fragment }): Hit => ({
      group: 'Pages',
      label,
      detail: hint,
      icon,
      path,
      fragment,
    }),
  );
  if (!query) return pages;
  return [
    ...best(vessels, query, (v) => [v.name ?? '', String(v.mmsi)], LIMIT).map((v): Hit => ({
      group: 'Ships',
      label: v.name ?? 'Unnamed ship',
      detail: `MMSI ${v.mmsi} · risk ${(v.risk?.riskLevel ?? 'unknown').toLowerCase()}`,
      icon: 'icon-ship',
      path: '/',
      params: { mmsi: v.mmsi },
      origin: v.dataOrigin,
    })),
    ...best(ports, query, (p) => [p.name, p.locode], LIMIT).map((p): Hit => ({
      group: 'Ports',
      label: p.name,
      detail: p.locode,
      icon: 'pi pi-warehouse',
      path: '/',
      params: { port: p.locode },
    })),
    ...pages,
  ];
}

function best<T>(items: T[], query: string, texts: (item: T) => string[], limit: number): T[] {
  const rank = (item: T) =>
    Math.min(
      ...texts(item).map((text) => {
        const at = ` ${text.toLowerCase()}`.indexOf(` ${query}`);
        if (at === 0) return 0;
        if (at > 0) return 1;
        return text.toLowerCase().includes(query) ? 2 : 3;
      }),
    );
  return items
    .map((item) => ({ item, rank: rank(item) }))
    .filter((r) => r.rank < 3)
    .sort((a, b) => a.rank - b.rank)
    .slice(0, limit)
    .map((r) => r.item);
}
