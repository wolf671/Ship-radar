import { httpResource } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Chokepoint, Page, Port, TrackFeature, VesselDetail, VesselSummary } from './models';

const BASE = '/api/v1';

/**
 * Typed resources of the backend API. Call these in an injection context, such as a field initializer. A resource with
 * parameters loads again when they change, and stays idle while they are undefined.
 */
@Injectable({ providedIn: 'root' })
export class ApiClient {
  /** @param version loads again whenever this returns a new object */
  vessels(version: () => object | undefined) {
    return httpResource<Page<VesselSummary>>(() =>
      version() ? { url: `${BASE}/vessels`, params: { limit: 2000 } } : undefined,
    );
  }

  vessel(mmsi: () => number | undefined) {
    return httpResource<VesselDetail>(() => (mmsi() ? `${BASE}/vessels/${mmsi()}` : undefined));
  }

  track(mmsi: () => number | undefined, hours = 6) {
    return httpResource<TrackFeature>(() =>
      mmsi() ? { url: `${BASE}/vessels/${mmsi()}/track`, params: { hours } } : undefined,
    );
  }

  topRisk(limit = 20) {
    return httpResource<VesselSummary[]>(() => ({ url: `${BASE}/risk/top`, params: { limit } }));
  }

  ports() {
    return httpResource<Port[]>(() => `${BASE}/ports`);
  }

  chokepoints() {
    return httpResource<Chokepoint[]>(() => `${BASE}/chokepoints`);
  }
}
