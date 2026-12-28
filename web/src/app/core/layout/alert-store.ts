import {
  computed,
  effect,
  inject,
  Injectable,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { MessageService } from '@openng/optimus-ui/api';
import { ApiClient } from '../api/api-client';
import { Alert, DataOrigin, VesselSummary } from '../api/models';
import { SseService } from '../sse/sse-service';

export interface AlertEntry {
  mmsi: number;
  name: string;
  /** Missing when the ship was already HIGH as the page opened. */
  alert?: Alert;
  dataOrigin: DataOrigin;
}

/** The ships that are HIGH now, and the alerts of the stream since the page opened. */
@Injectable({ providedIn: 'root' })
export class AlertStore {
  private readonly stream = inject(SseService);
  /** A new object loads again. */
  private readonly request = signal<{ riskLevel: 'HIGH'; limit: number } | undefined>(undefined);
  private readonly resource = inject(ApiClient).vessels(this.request);
  /** Keeps the last good answer while the next one loads or fails. */
  private readonly loaded = linkedSignal<VesselSummary[] | undefined, VesselSummary[]>({
    source: () => (this.resource.hasValue() ? this.resource.value().items : undefined),
    computation: (items, previous) => items ?? previous?.value ?? [],
  });
  private readonly messages = inject(MessageService);

  private readonly newest = computed(() => {
    const newest = new Map<number, Alert>();
    for (const alert of this.stream.alerts()) {
      if (!newest.has(alert.mmsi)) newest.set(alert.mmsi, alert);
    }
    return newest;
  });

  /** The list from backend, with what the stream said since. */
  readonly high = computed<AlertEntry[]>(() => {
    const scores = new Map(
      this.loaded().map((v) => [
        v.mmsi,
        { score: v.risk?.riskScore ?? 0, dataOrigin: v.dataOrigin },
      ]),
    );
    for (const { mmsi, riskLevel, riskScore, dataOrigin } of this.stream.updates().values()) {
      if (riskLevel === 'HIGH') scores.set(mmsi, { score: riskScore ?? 0, dataOrigin });
      else scores.delete(mmsi);
    }
    return [...scores]
      .sort(([, a], [, b]) => b.score - a.score)
      .map(([mmsi, { dataOrigin }]) => this.entry(mmsi, dataOrigin));
  });
  private readonly names = linkedSignal<VesselSummary[], ReadonlyMap<number, string | null>>({
    source: this.loaded,
    // A ship that is no longer HIGH keeps its name under "Earlier"
    computation: (items, previous) =>
      new Map([...(previous?.value ?? []), ...items.map((v) => [v.mmsi, v.name] as const)]),
  });
  readonly earlier = computed<AlertEntry[]>(() => {
    const high = new Set(this.high().map((e) => e.mmsi));
    return [...this.newest().values()]
      .filter((a) => !high.has(a.mmsi))
      .map((a) => this.entry(a.mmsi, a.dataOrigin));
  });

  private announced = 0;
  /** Ships whose name was missing. Each one loads the list again at most once. */
  private readonly asked = new Set<number>();

  constructor() {
    effect(() => {
      if (this.stream.opens() > 0) this.load();
    });
    effect(() => {
      if (this.resource.isLoading()) return;
      const names = this.names();
      const nameless = [
        ...this.stream.alerts().map((a) => a.mmsi),
        ...this.high().map((entry) => entry.mmsi),
      ].filter((mmsi) => !names.has(mmsi) && !this.asked.has(mmsi));
      if (nameless.length > 0) {
        nameless.forEach((mmsi) => this.asked.add(mmsi));
        this.load();
      }
    });
    effect(() => {
      const alerts = this.stream.alerts();
      // The names come first
      if (this.resource.isLoading()) return;
      const fresh = alerts.filter((a) => a.id > this.announced);
      this.announced = Math.max(this.announced, ...alerts.map((a) => a.id));
      untracked(() => {
        for (const alert of fresh.reverse()) {
          this.messages.add({
            severity: 'secondary',
            summary: `High risk: ${this.name(alert.mmsi)}`,
            detail: alert.message,
            data: alert,
            life: 15_000,
          });
        }
      });
    });
  }

  private entry(mmsi: number, dataOrigin: DataOrigin): AlertEntry {
    const alert = this.newest().get(mmsi);
    return { mmsi, name: this.name(mmsi), alert, dataOrigin: alert?.dataOrigin ?? dataOrigin };
  }

  private load(): void {
    this.request.set({ riskLevel: 'HIGH', limit: 200 });
  }

  private name(mmsi: number): string {
    return this.names().get(mmsi) ?? `Ship ${mmsi}`;
  }
}
