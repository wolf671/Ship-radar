import { HttpContext, httpResource } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { SILENT } from '../interceptors/error-interceptor';
import {
  AskAnswer,
  Chokepoint,
  CongestionDay,
  CoverageArea,
  DelayGroup,
  EtaAccuracy,
  Explanation,
  LateShip,
  MapVessel,
  Page,
  Port,
  PortRisk,
  ReportSummary,
  RiskLevel,
  RiskScore,
  Signal,
  TrackFeature,
  VesselDetail,
  VesselSummary,
} from './models';

const BASE = '/api/v1';

/** For pages that repeat a request and show its failure themselves, instead of a message every time. */
function silent(url: string, params: Record<string, string | number> = {}) {
  return { url, params, context: new HttpContext().set(SILENT, true) };
}

/**
 * Typed resources of the backend API. Call these in an injection context, such as a field initializer. A resource with
 * parameters loads again when they change, and stays idle while they are undefined.
 */
@Injectable({ providedIn: 'root' })
export class ApiClient {
  /** All ships of an area: west, south, east, north. @param request a new object loads again */
  mapVessels(request: () => { area: readonly number[] } | undefined) {
    return httpResource<MapVessel[]>(() => {
      const area = request()?.area;
      return area ? silent(`${BASE}/vessels/map`, { bbox: area.join() }) : undefined;
    });
  }

  /** The highest risk first. @param query a new object loads again */
  vessels(
    query: () => { q?: string; riskLevel?: RiskLevel; limit: number; offset?: number } | undefined,
  ) {
    return httpResource<Page<VesselSummary>>(() => {
      const params = query();
      return params ? silent(`${BASE}/vessels`, { ...params }) : undefined;
    });
  }

  coverage() {
    return httpResource<CoverageArea[]>(() => silent(`${BASE}/coverage`));
  }

  vessel(mmsi: () => number | undefined) {
    return httpResource<VesselDetail>(() => (mmsi() ? `${BASE}/vessels/${mmsi()}` : undefined));
  }

  /** One sentence on the score. The panel has the main reason without it, so a failure stays silent. */
  explanation(vessel: () => { mmsi: number } | undefined) {
    return httpResource<Explanation>(() => {
      const mmsi = vessel()?.mmsi;
      return mmsi
        ? {
            url: `${BASE}/vessels/${mmsi}/explanation`,
            context: new HttpContext().set(SILENT, true),
          }
        : undefined;
    });
  }

  /** The page shows a failure itself. @param question a new object asks again */
  ask(question: () => { question: string } | undefined) {
    return httpResource<AskAnswer>(() => {
      const body = question();
      return body
        ? {
            url: `${BASE}/ask`,
            method: 'POST',
            body,
            context: new HttpContext().set(SILENT, true),
          }
        : undefined;
    });
  }

  track(mmsi: () => number | undefined, hours = 6) {
    return httpResource<TrackFeature>(() =>
      mmsi() ? { url: `${BASE}/vessels/${mmsi()}/track`, params: { hours } } : undefined,
    );
  }

  /** Oldest first. The panel shows a failure itself. */
  scores(mmsi: () => number | undefined, hours = 24) {
    return httpResource<RiskScore[]>(() =>
      mmsi() ? silent(`${BASE}/vessels/${mmsi()}/scores`, { hours }) : undefined,
    );
  }

  topRisk(limit = 20) {
    return httpResource<VesselSummary[]>(() => silent(`${BASE}/risk/top`, { limit }));
  }

  reportSummary() {
    return httpResource<ReportSummary>(() => silent(`${BASE}/reports/summary`));
  }

  portsAtRisk() {
    return httpResource<PortRisk[]>(() => silent(`${BASE}/reports/ports-at-risk`));
  }

  lateShips(port: () => string | undefined) {
    return httpResource<LateShip[]>(() => {
      const locode = port();
      return locode ? silent(`${BASE}/reports/late-ships`, { locode }) : undefined;
    });
  }

  congestionTrend(port: () => string | undefined) {
    return httpResource<CongestionDay[]>(() => {
      const locode = port();
      return locode ? silent(`${BASE}/reports/congestion-trend`, { locode }) : undefined;
    });
  }

  etaAccuracy() {
    return httpResource<EtaAccuracy[]>(() => silent(`${BASE}/reports/eta-accuracy`));
  }

  delayByRoute() {
    return httpResource<DelayGroup[]>(() => silent(`${BASE}/reports/delay-by-route`));
  }

  ports() {
    return httpResource<Port[]>(() => `${BASE}/ports`);
  }

  chokepoints() {
    return httpResource<Chokepoint[]>(() => `${BASE}/chokepoints`);
  }

  /** What is valid now, most severe first. */
  activeSignals() {
    return httpResource<Page<Signal>>(() =>
      silent(`${BASE}/signals`, { active: 'true', limit: 1000 }),
    );
  }
}
