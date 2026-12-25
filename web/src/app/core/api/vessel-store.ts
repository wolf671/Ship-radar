import { computed, DestroyRef, effect, inject, Injectable, linkedSignal, signal } from '@angular/core';
import { ReceivedUpdate, SseService } from '../sse/sse-service';
import { ApiClient } from './api-client';
import { DataOrigin, Page, RiskLevel, VesselSummary } from './models';

/** What the map and the vessel list show: the snapshot with the live updates on top. */
export interface LiveVessel {
  mmsi: number;
  name: string | null;
  lengthM: number | null;
  lat: number;
  lon: number;
  sog: number | null;
  cog: number | null;
  riskLevel: RiskLevel | null;
  riskScore: number | null;
  dataOrigin: DataOrigin;
}

interface Snapshot {
  items: VesselSummary[];
  requestedAt: number;
}

const MIN_RELOAD_MS = 30_000;

/** Updates that arrived before the snapshot was requested are older than the snapshot, so they are ignored. */
export function mergeVessels(
  snapshot: Snapshot,
  updates: ReadonlyMap<number, ReceivedUpdate>,
): LiveVessel[] {
  const vessels = new Map<number, LiveVessel>();
  for (const { mmsi, name, lengthM, position, risk, dataOrigin } of snapshot.items) {
    if (!position) continue;
    const { lat, lon, sog, cog } = position;
    const riskLevel = risk?.riskLevel ?? null;
    const riskScore = risk?.riskScore ?? null;
    vessels.set(mmsi, { mmsi, name, lengthM, lat, lon, sog, cog, riskLevel, riskScore, dataOrigin });
  }
  for (const { receivedAt, ...update } of updates.values()) {
    if (receivedAt < snapshot.requestedAt) continue;
    const known = vessels.get(update.mmsi);
    vessels.set(update.mmsi, {
      ...update,
      name: known?.name ?? null,
      lengthM: known?.lengthM ?? null,
    });
  }
  return [...vessels.values()];
}

@Injectable({ providedIn: 'root' })
export class VesselStore {
  private readonly stream = inject(SseService);
  private readonly request = signal<{ at: number } | undefined>(undefined);
  // ponytail: one page of 2000 vessels. Load by map area when a provider has more
  private readonly resource = inject(ApiClient).vessels(this.request);

  /** Keeps the last good snapshot while the next one loads or fails. */
  private readonly snapshot = linkedSignal<Page<VesselSummary> | undefined, Snapshot | undefined>({
    source: () => (this.resource.hasValue() ? this.resource.value() : undefined),
    computation: (page, previous) =>
      page ? { items: page.items, requestedAt: this.request()?.at ?? 0 } : previous?.value,
  });

  readonly vessels = computed(() =>
    mergeVessels(this.snapshot() ?? { items: [], requestedAt: 0 }, this.stream.updates()),
  );
  readonly loaded = computed(() => this.snapshot() !== undefined);
  readonly failed = computed(() => !this.loaded() && this.resource.error() !== undefined);
  readonly hasSimulated = computed(() =>
    this.vessels().some((v) => v.dataOrigin === 'SIMULATED' || v.dataOrigin === 'SYNTHETIC'),
  );

  /** Vessels without a name in the stream. Each one triggers at most one reload. */
  private readonly asked = new Set<number>();
  private timer?: ReturnType<typeof setTimeout>;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));

    // The stream comes first, so nothing is missed between the snapshot and the first event. The vessels still load when
    // the stream is unavailable.
    effect(() => {
      if (this.stream.opens() > 0 || this.stream.state() === 'reconnecting') this.reload();
    });

    effect(() => {
      const snapshot = this.snapshot();
      if (!snapshot) return;
      const known = new Set(snapshot.items.map((v) => v.mmsi));
      const unknown = [...this.stream.updates().keys()].filter(
        (mmsi) => !known.has(mmsi) && !this.asked.has(mmsi),
      );
      if (unknown.length > 0) {
        unknown.forEach((mmsi) => this.asked.add(mmsi));
        this.reload();
      }
    });
  }

  /** Loads the snapshot now, or as soon as the last request is 30 seconds old. */
  private reload(): void {
    clearTimeout(this.timer);
    const last = this.lastRequestAt;
    const wait = last === undefined ? 0 : last + MIN_RELOAD_MS - Date.now();
    if (wait > 0) {
      this.timer = setTimeout(() => this.reload(), wait);
    } else {
      this.lastRequestAt = Date.now();
      this.request.set({ at: this.lastRequestAt });
    }
  }

  private lastRequestAt?: number;
}
