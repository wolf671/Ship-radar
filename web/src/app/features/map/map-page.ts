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
import { Router } from '@angular/router';
import { ApiClient } from '../../core/api/api-client';
import { SignalType } from '../../core/api/models';
import { SignalStore } from '../../core/api/signal-store';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { VesselStore } from '../../core/api/vessel-store';
import { creditedSources } from '../../shared/signals';
import { Loading } from '../../shared/ui/loading';
import { FilterBar } from './filter-bar';
import { LayerToggles } from './layer-toggles';
import { MapCredits } from './map-credits';
import { MapView } from './map-view';
import { busiestRegion, INDIA, Viewport } from './regions';
import { filterVessels, VesselFilter } from './vessel-filter';
import { VesselPanel } from './vessel-panel';

@Component({
  selector: 'app-map-page',
  imports: [FilterBar, LayerToggles, Loading, MapCredits, MapView, VesselPanel],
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

  /** News mostly repeats the places of the other signals, so it starts switched off. */
  protected readonly layers = signal<SignalType[]>([
    'CHOKEPOINT',
    'CONGESTION',
    'WEATHER',
    'DISASTER',
  ]);
  protected readonly signals = computed(() =>
    this.signalStore.signals().filter((s) => this.layers().includes(s.type)),
  );
  /** PortWatch already has a credit for the ports. */
  protected readonly signalSources = computed(() =>
    creditedSources(this.signals()).filter((source) => source !== 'portwatch'),
  );

  /** Waits for the first status answer. Without backend the online map is still worth a try. */
  protected readonly allowOnline = computed(() => {
    const status = this.status();
    return status !== undefined && status?.demoMode !== 'offline';
  });
  protected readonly online = signal(false);
  protected readonly viewport = signal<Viewport | undefined>(undefined);

  /** Selected on the map, so it is already in view. */
  private clicked?: number;
  private shown?: number;

  constructor() {
    // The first look: the vessel from the address, otherwise where most vessels are, or where the offline demo happens.
    // Later, a link to another vessel, such as that of an alert, moves the map there.
    effect(() => {
      const status = this.status();
      const mmsi = this.mmsi();
      if (!this.store.loaded() || status === undefined) return;
      const same = mmsi === undefined || mmsi === this.shown;
      this.shown = mmsi;
      if (untracked(this.viewport) && same) return;
      if (mmsi !== undefined && mmsi === this.clicked) return;
      const vessel = untracked(this.live);
      this.viewport.set(
        vessel
          ? { center: [vessel.lon, vessel.lat], zoom: 7 }
          : {
              bounds: (status?.demoMode === 'offline'
                ? INDIA
                : busiestRegion(untracked(this.store.vessels))
              ).bounds,
            },
      );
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

  protected select(mmsi: number | null): void {
    this.clicked = mmsi ?? undefined;
    void this.router.navigate([], { queryParams: { mmsi } });
  }
}
