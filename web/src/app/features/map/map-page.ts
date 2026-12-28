import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Skeleton } from '@openng/optimus-ui/skeleton';
import { ApiClient } from '../../core/api/api-client';
import { DataOrigin } from '../../core/api/models';
import { SignalStore } from '../../core/api/signal-store';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { VesselStore } from '../../core/api/vessel-store';
import { AppDock, DockItem } from '../../core/layout/dock';
import { clipPath, creditedSources, SIGNAL_TYPES } from '../../shared/signals';
import { toggle } from '../../shared/toggle';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { FilterBar } from './filter-bar';
import { MapCredits } from './map-credits';
import { MapView } from './map-view';
import { REGIONS, startRegion, Viewport } from './regions';
import { filterVessels, VesselFilter } from './vessel-filter';
import { VesselDrawer } from './vessel-drawer';

const REGION_ICONS: Record<string, string> = { BALTIC: 'pi pi-compass', INDIA: 'pi pi-globe' };

@Component({
  selector: 'app-map-page',
  imports: [
    AppDock,
    FilterBar,
    MapCredits,
    MapView,
    OriginBadge,
    RouterLink,
    Skeleton,
    VesselDrawer,
  ],
  templateUrl: './map-page.html',
  styleUrl: './map-page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MapPage {
  private readonly router = inject(Router);
  private readonly api = inject(ApiClient);
  protected readonly store = inject(VesselStore);
  private readonly signalStore = inject(SignalStore);
  private readonly status = inject(SystemStatusStore).status;

  /** The selected vessel, from the address: /?mmsi=230000001 */
  readonly mmsi = input(undefined, {
    transform: (value: string | undefined) =>
      value && /^\d{1,9}$/.test(value) ? +value : undefined,
  });

  /** A port to look at, from the search: /?port=INNSA */
  readonly port = input<string>();

  protected readonly detail = this.api.vessel(this.mmsi);
  protected readonly trackResource = this.api.track(this.mmsi);
  private readonly portsResource = this.api.ports();
  private readonly chokepointsResource = this.api.chokepoints();

  // value() throws after a failed request
  protected readonly vessel = computed(() =>
    this.detail.hasValue() ? this.detail.value() : undefined,
  );
  /** Changes with the level or the model, not with every score: each sentence of an LLM costs money. */
  private readonly toExplain = computed(
    () => {
      const vessel = this.vessel();
      const risk = vessel?.risk;
      return vessel && risk && risk.riskLevel !== 'LOW'
        ? { mmsi: vessel.mmsi, level: risk.riskLevel, model: risk.modelVersion }
        : undefined;
    },
    { equal: (a, b) => a?.mmsi === b?.mmsi && a?.level === b?.level && a?.model === b?.model },
  );
  private readonly explanationResource = this.api.explanation(this.toExplain);
  protected readonly explanation = computed(() =>
    this.explanationResource.hasValue() ? this.explanationResource.value() : undefined,
  );
  protected readonly track = computed(() =>
    this.trackResource.hasValue() ? this.trackResource.value() : undefined,
  );
  protected readonly ports = computed(() =>
    this.portsResource.hasValue() ? this.portsResource.value() : [],
  );
  protected readonly chokepoints = computed(() =>
    this.chokepointsResource.hasValue() ? this.chokepointsResource.value() : [],
  );

  protected readonly filter = signal<VesselFilter>({ risk: [], origins: [] });
  protected readonly filtered = computed(() => filterVessels(this.store.vessels(), this.filter()));
  protected readonly shownCount = computed(
    () => filterVessels(this.store.inView(), this.filter()).length,
  );
  protected readonly origins = computed(
    () => [...new Set(this.store.vessels().map((v) => v.dataOrigin))].sort(),
    { equal: (a, b) => a.join() === b.join() },
  );
  protected readonly live = computed(() =>
    this.store.vessels().find((v) => v.mmsi === this.mmsi()),
  );
  protected readonly showsDigitraffic = computed(() =>
    this.origins().some((origin) => origin === 'LIVE_DIGITRAFFIC' || origin === 'REPLAY'),
  );
  protected readonly showsOpenWaters = computed(() => this.origins().includes('LIVE_OTHER'));

  /** News mostly repeats the places of the other signals, so it starts switched off. */
  protected readonly layers = signal(['SHIPS', 'CHOKEPOINT', 'CONGESTION', 'WEATHER', 'DISASTER']);
  protected readonly signals = computed(() =>
    this.signalStore.signals().filter((s) => this.layers().includes(s.type)),
  );
  /** Made-up or replayed signals say so beside the filters. */
  protected readonly notLive = computed(() =>
    [...new Set<DataOrigin>(this.signals().map((s) => s.dataOrigin))]
      .filter((origin) => !origin.startsWith('LIVE_'))
      .sort(),
  );
  protected readonly dock = computed<DockItem[]>(() => [
    { id: 'SHIPS', label: 'Ships', icon: 'icon-ship', active: this.layers().includes('SHIPS') },
    ...SIGNAL_TYPES.map(({ type, label, icon, color, shape }) => ({
      id: type,
      label,
      icon,
      active: this.layers().includes(type),
      color,
      shape: clipPath(shape),
    })),
    ...REGIONS.map(({ id, name }) => ({ id, label: name, icon: REGION_ICONS[id] })),
  ]);
  /** Without those that already have a credit for the ports or the ships. */
  protected readonly signalSources = computed(() =>
    creditedSources(this.signals()).filter(
      (source) =>
        source !== 'portwatch' &&
        !(source === 'ais' && this.showsDigitraffic()) &&
        !(source === 'ais-openwaters' && this.showsOpenWaters()),
    ),
  );

  /** Waits for the first status answer. Without backend the online map is still worth a try. */
  protected readonly allowOnline = computed(() => {
    const status = this.status();
    return status !== undefined && status?.demoMode !== 'offline';
  });
  protected readonly online = signal(false);
  protected readonly viewport = signal<Viewport | undefined>(undefined);
  /** The middle of what the open panel leaves free. */
  protected readonly offset = computed<[number, number]>(() => {
    if (!this.mmsi()) return [0, 0];
    return window.innerWidth < 768 ? [0, -0.25 * window.innerHeight] : [-200, 0];
  });

  /** Selected on the map, so it is already in view. */
  private clicked?: number;
  private shown?: number;

  constructor() {
    // The first look: the vessel from the address, otherwise the region of the data sources.
    // Later, a link to another vessel, such as that of an alert, moves the map there.
    effect(() => {
      const status = this.status();
      const mmsi = this.mmsi();
      const vessel = this.vessel();
      const failed = this.detail.error() !== undefined;
      if (status === undefined) return;
      const same = mmsi === undefined || mmsi === this.shown;
      if (untracked(this.viewport) && same) return;
      if (mmsi !== undefined && mmsi !== this.clicked && vessel?.mmsi !== mmsi && !failed) return;
      this.shown = mmsi;
      if (mmsi !== undefined && mmsi === this.clicked) return;
      const place = mmsi === undefined ? undefined : vessel?.position;
      this.viewport.set(
        place
          ? { center: [place.lon, place.lat], zoom: 7 }
          : { bounds: startRegion(status).bounds },
      );
    });
    effect(() => {
      const port = this.ports().find((p) => p.locode === this.port());
      if (port) this.viewport.set({ center: [port.lon, port.lat], zoom: 8 });
    });
    // A new score has a new reason, which the stream does not carry
    effect(() => {
      const score = this.live()?.riskScore;
      const shown = untracked(this.vessel);
      if (shown && score != null && score !== shown.risk?.riskScore) {
        untracked(() => this.detail.reload());
      }
    });
    // The scorer can change while the score stays the same
    const timer = setInterval(() => this.detail.reload(), 20_000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  /** An icon of the dock: a region moves the map, the others are layers. */
  protected pick(id: string): void {
    const region = REGIONS.find((r) => r.id === id);
    if (region) this.viewport.set({ bounds: region.bounds });
    else this.layers.update((layers) => toggle(layers, id));
  }

  protected select(mmsi: number | null): void {
    this.clicked = mmsi ?? undefined;
    void this.router.navigate([], { queryParams: { mmsi } });
  }
}
