// Mirrors contracts/backend-api.yaml

export type DataOrigin =
  'LIVE_DIGITRAFFIC' | 'LIVE_OTHER' | 'REPLAY' | 'SIMULATED' | 'SYNTHETIC' | 'PAID_TRIAL';

export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH';

export interface Page<T> {
  items: T[];
  total: number;
  limit: number;
  offset: number;
}

export interface Position {
  ts: string;
  lat: number;
  lon: number;
  sog: number | null;
  cog: number | null;
  navStatus: number | null;
  /** Who heard the ship. Only for LIVE_OTHER. */
  source: string | null;
  dataOrigin: DataOrigin;
}

export interface RiskScore {
  ts: string;
  riskScore: number;
  riskLevel: RiskLevel;
  components: Record<string, number>;
  topReason: string;
  etaHours: number | null;
  delayHours: number | null;
  /** Empty unless the scorer is ML. */
  etaReasons: string[];
  /** What the arrival model was trained on. Null unless the scorer is ML. */
  etaModelOrigin: DataOrigin | null;
  anomalyFlag: boolean;
  anomalyReasons: string[];
  modelVersion: string;
  scorer: 'RULE' | 'ML' | 'RULE_FALLBACK';
  dataOrigin: DataOrigin;
}

export interface VesselSummary {
  mmsi: number;
  name: string | null;
  shipType: number | null;
  lengthM: number | null;
  /** Null only in the detail of a vessel that was not seen in the last 24 hours. */
  position: Position | null;
  risk: RiskScore | null;
  dataOrigin: DataOrigin;
}

/** Only what the map draws. */
export interface MapVessel {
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

export interface CoverageArea {
  id: string;
  name: string;
  /** west, south, east, north */
  bbox: [number, number, number, number];
  /** Live ships of the last 30 minutes. */
  ships: number;
  simulatedShips: number;
  sources: { source: string; ships: number; dataOrigin: DataOrigin }[];
  lastUpdate: string | null;
}

export interface VesselDetail extends VesselSummary {
  imo: number | null;
  callSign: string | null;
  widthM: number | null;
  draughtM: number | null;
  destination: string | null;
  destLocode: string | null;
  /** Along the sea route. Null when unknown. */
  remainingNm: number | null;
  /** The clock of the ETAs. Null for real vessels. */
  simulatedClock: { time: string; speedup: number } | null;
  reportedEta: string | null;
  predictedEta: string | null;
}

export interface TrackFeature {
  type: 'Feature';
  geometry: { type: 'LineString'; coordinates: [number, number][] } | null;
  properties: {
    mmsi: number;
    times: string[];
    speeds: (number | null)[];
    dataOrigin: DataOrigin | null;
  };
}

/** One vessel in the `positions` stream event. */
/** Sent once when a vessel turns HIGH. */
export interface Alert {
  id: number;
  mmsi: number;
  ts: string;
  riskLevel: RiskLevel;
  message: string;
  dataOrigin: DataOrigin;
}

export interface VesselUpdate {
  mmsi: number;
  lat: number;
  lon: number;
  sog: number | null;
  cog: number | null;
  riskLevel: RiskLevel | null;
  riskScore: number | null;
  dataOrigin: DataOrigin;
}

/** template: a fixed text or query, not written by an LLM. */
export type LanguageProvider = 'anthropic' | 'template';

export interface Explanation {
  mmsi: number;
  /** Can come from an LLM: show it as text only. */
  explanation: string;
  provider: LanguageProvider;
  modelVersion: string;
  dataOrigin: DataOrigin;
}

export type AskValue = string | number | boolean | null;

export interface AskAnswer {
  question: string;
  sql: string;
  explanation: string;
  columns: string[];
  rows: AskValue[][];
  truncated: boolean;
  dataOrigins: DataOrigin[];
  provider: LanguageProvider;
}

export interface Port {
  locode: string;
  name: string;
  country: string;
  lat: number;
  lon: number;
  congestionIdx: number | null;
  source: string;
  dataOrigin: DataOrigin | null;
}

export interface Chokepoint {
  id: string;
  name: string;
  lat: number;
  lon: number;
  riskIdx: number | null;
  /** Last day of the ship counts behind the index. */
  asOf: string | null;
  source: string;
  dataOrigin: DataOrigin | null;
}

/** Records per origin. */
export type OriginMix = Partial<Record<DataOrigin, number>>;

export interface ReportSummary {
  shipsTracked: number;
  shipsHigh: number;
  shipsWithoutPort: number;
  /** Ships behind the average. */
  shipsWithDelay: number;
  avgDelayHours: number | null;
  originMix: OriginMix;
  etaModelOrigin: DataOrigin | null;
}

export interface PortRisk {
  locode: string;
  name: string;
  country: string;
  shipsTotal: number;
  shipsHigh: number;
  shipsMedium: number;
  avgDelayHours: number | null;
  waitingNow: number | null;
  originMix: OriginMix;
  dataOrigin: DataOrigin | null;
  etaModelOrigin: DataOrigin | null;
}

export interface LateShip {
  mmsi: number;
  name: string;
  reportedEta: string | null;
  predictedEta: string | null;
  delayHours: number;
  riskScore: number;
  riskLevel: RiskLevel;
  dataOrigin: DataOrigin;
  etaModelOrigin: DataOrigin | null;
}

export interface DelayGroup {
  kind: 'ROUTE' | 'CHOKEPOINT';
  name: string;
  /** Voyages behind the numbers. */
  n: number;
  avgDelayHours: number;
  p90DelayHours: number;
  originMix: OriginMix;
  dataOrigin: DataOrigin;
  etaModelOrigin: DataOrigin | null;
}

/** Predicted against actual arrivals. Live and other ships never share a record. */
export interface EtaAccuracy {
  hoursBefore: number;
  arrivals: number;
  modelErrorHours: number;
  /** Positive: ships arrive earlier than predicted. */
  modelBiasHours: number;
  reportedErrorHours: number;
  /** Arrivals for which the model was closer than the crew. */
  modelCloser: number;
  originMix: OriginMix;
  dataOrigin: DataOrigin;
  etaModelOrigin: DataOrigin | null;
}

export interface CongestionDay {
  day: string;
  vesselsWaiting: number | null;
  medianWaitHours: number | null;
  portwatchCalls: number | null;
  source: string;
  dataOrigin: DataOrigin;
}

export type SignalType = 'WEATHER' | 'DISASTER' | 'NEWS' | 'CHOKEPOINT' | 'CONGESTION';

export interface Signal {
  id: number;
  type: SignalType;
  source: string;
  severity: number;
  /** Written by the provider: show it as text only. */
  title: string;
  lat: number | null;
  lon: number | null;
  relatedLocode: string | null;
  relatedChokepoint: string | null;
  validFrom: string | null;
  validTo: string | null;
  url: string | null;
  asOf: string | null;
  dataOrigin: DataOrigin;
}

export interface DataSourceStatus {
  source: string;
  lastSuccessAt: string | null;
  lastErrorAt: string | null;
  lastError: string | null;
  recordsLastRun: number | null;
}

export interface SystemStatus {
  mlAvailable: boolean;
  dbAvailable: boolean;
  demoMode: string;
  providers: { name: string; healthy: boolean }[];
  dataSources: DataSourceStatus[];
}
