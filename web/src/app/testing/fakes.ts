import { Signal, VesselUpdate, VesselSummary } from '../core/api/models';

/** Stands in for the browser's EventSource. */
export class FakeEventSource extends EventTarget {
  static instances: FakeEventSource[] = [];
  static get latest(): FakeEventSource {
    return FakeEventSource.instances[FakeEventSource.instances.length - 1];
  }

  closed = false;

  constructor(readonly url: string) {
    super();
    FakeEventSource.instances.push(this);
  }

  open(): void {
    this.dispatchEvent(new Event('open'));
  }

  fail(): void {
    this.dispatchEvent(new Event('error'));
  }

  send(type: string, data: unknown): void {
    this.dispatchEvent(new MessageEvent(type, { data: JSON.stringify(data) }));
  }

  close(): void {
    this.closed = true;
  }
}

export function update(mmsi: number, changes: Partial<VesselUpdate> = {}): VesselUpdate {
  return {
    mmsi,
    lat: 10,
    lon: 70,
    sog: 12,
    cog: 90,
    riskLevel: null,
    riskScore: null,
    dataOrigin: 'SIMULATED',
    ...changes,
  };
}

export function summary(mmsi: number, changes: Partial<VesselSummary> = {}): VesselSummary {
  return {
    mmsi,
    name: `SHIP ${mmsi}`,
    shipType: 70,
    lengthM: 200,
    position: {
      ts: '2026-12-25T10:00:00Z',
      lat: 5,
      lon: 65,
      sog: 10,
      cog: 80,
      navStatus: 0,
      dataOrigin: 'SIMULATED',
    },
    risk: null,
    dataOrigin: 'SIMULATED',
    ...changes,
  };
}

export function riskSignal(id: number, changes: Partial<Signal> = {}): Signal {
  return {
    id,
    type: 'NEWS',
    source: 'gdelt',
    severity: 0.3,
    title: `Signal ${id}`,
    lat: null,
    lon: null,
    relatedLocode: null,
    relatedChokepoint: null,
    validFrom: '2026-12-25T10:00:00Z',
    validTo: null,
    url: null,
    asOf: null,
    dataOrigin: 'LIVE_OTHER',
    ...changes,
  };
}
