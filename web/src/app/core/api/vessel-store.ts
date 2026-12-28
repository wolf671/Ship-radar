import {
  computed,
  DestroyRef,
  effect,
  inject,
  Injectable,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { ReceivedUpdate, SseService } from '../sse/sse-service';
import { ApiClient } from './api-client';
import { Area, contains, covers, muchWider, pad, WORLD } from './area';
import { MapVessel } from './models';

/** What the map shows: the snapshot with the live updates on top. */
export type LiveVessel = MapVessel;

interface Snapshot {
  items: MapVessel[];
  requestedAt: number;
  area: Area;
}

const MIN_RELOAD_MS = 30_000;

/**
 * Updates that arrived before the snapshot was requested are older than the snapshot, so they are ignored. So are those of
 * other ships far away: the stream has the ships of the whole world.
 */
export function mergeVessels(
  snapshot: Snapshot,
  updates: ReadonlyMap<number, ReceivedUpdate>,
): LiveVessel[] {
  const vessels = new Map<number, LiveVessel>(snapshot.items.map((v) => [v.mmsi, v]));
  for (const { receivedAt, ...update } of updates.values()) {
    if (receivedAt < snapshot.requestedAt) continue;
    const known = vessels.get(update.mmsi);
    if (!known && !contains(snapshot.area, update.lat, update.lon)) continue;
    vessels.set(update.mmsi, {
      ...update,
      name: known?.name ?? null,
      lengthM: known?.lengthM ?? null,
    });
  }
  return [...vessels.values()];
}

/** The ships of the area that the map shows. */
@Injectable({ providedIn: 'root' })
export class VesselStore {
  private readonly stream = inject(SseService);
  private readonly request = signal<{ at: number; area: Area } | undefined>(undefined);
  private readonly resource = inject(ApiClient).mapVessels(this.request);
  /** With some room around the view of the map. Unknown until the map is there. */
  private readonly area = signal<Area | undefined>(undefined);
  private readonly view = signal<Area>(WORLD);

  /** Keeps the last good snapshot while the next one loads or fails. */
  private readonly snapshot = linkedSignal<MapVessel[] | undefined, Snapshot | undefined>({
    source: () => (this.resource.hasValue() ? this.resource.value() : undefined),
    computation: (items, previous) => {
      const request = untracked(this.request);
      return items && request
        ? { items, requestedAt: request.at, area: request.area }
        : previous?.value;
    },
  });

  readonly vessels = computed(() =>
    mergeVessels(
      this.snapshot() ?? { items: [], requestedAt: 0, area: WORLD },
      this.stream.updates(),
    ),
  );
  /** Only what the map shows, without the room around it. */
  readonly inView = computed(() =>
    this.vessels().filter((v) => contains(this.view(), v.lat, v.lon)),
  );
  readonly loaded = computed(() => this.snapshot() !== undefined);
  readonly failed = computed(() => !this.loaded() && this.resource.error() !== undefined);

  /** Vessels without a name in the stream. Each one triggers at most one reload. */
  private readonly asked = new Set<number>();
  private timer?: ReturnType<typeof setTimeout>;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));

    // The stream comes first, so nothing is missed between the snapshot and the first event. The vessels still load when
    // the stream is unavailable.
    effect(() => {
      const ready = this.stream.opens() > 0 || this.stream.state() === 'reconnecting';
      if (ready && untracked(this.area)) this.reload();
    });

    effect(() => {
      const snapshot = this.snapshot();
      if (!snapshot) return;
      const known = new Set(snapshot.items.map((v) => v.mmsi));
      const unknown = [...this.stream.updates().values()].filter(
        (v) =>
          !known.has(v.mmsi) && !this.asked.has(v.mmsi) && contains(snapshot.area, v.lat, v.lon),
      );
      if (unknown.length > 0) {
        unknown.forEach((v) => this.asked.add(v.mmsi));
        this.reload();
      }
    });
  }

  /** The map moved. Loads the ships there, unless they are already loaded. */
  show(view: Area): void {
    this.view.set(view);
    const area = this.area();
    if (area && covers(area, view) && !muchWider(area, view)) return;
    this.area.set(pad(view));
    if (this.stream.opens() > 0 || this.stream.state() === 'reconnecting') this.retry();
  }

  /** The user asks again after a failure. */
  retry(): void {
    this.lastRequestAt = undefined;
    this.reload();
  }

  /** Loads the snapshot now, or as soon as the last request is 30 seconds old. */
  private reload(): void {
    clearTimeout(this.timer);
    const area = untracked(this.area);
    if (!area) return;
    const last = this.lastRequestAt;
    const wait = last === undefined ? 0 : last + MIN_RELOAD_MS - Date.now();
    if (wait > 0) {
      this.timer = setTimeout(() => this.reload(), wait);
    } else {
      this.lastRequestAt = Date.now();
      this.request.set({ at: this.lastRequestAt, area });
    }
  }

  private lastRequestAt?: number;
}
