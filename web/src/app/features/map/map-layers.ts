import type { FeatureCollection, LineString, Point } from 'geojson';
import type { ExpressionSpecification, LayerSpecification } from 'maplibre-gl';
import { Chokepoint, Port, Signal, TrackFeature } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { MapColors } from '../../core/theme/theme-service';
import { SIGNAL_TYPES } from '../../shared/signals';
import { ORIGIN_LABELS } from '../../shared/ui/origin-badge';

/** Below this speed the course of AIS is noise. */
const MOVING_KN = 0.5;

export function vesselFeatures(vessels: LiveVessel[]): FeatureCollection<Point> {
  return {
    type: 'FeatureCollection',
    features: vessels.map(({ mmsi, name, lat, lon, sog, cog, lengthM, riskLevel, riskScore }) => ({
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [lon, lat] },
      properties: {
        mmsi,
        lengthM,
        riskLevel,
        riskScore,
        cog,
        moving: cog !== null && (sog ?? 0) >= MOVING_KN,
        label: `${name ?? mmsi}\n${riskLevel ?? 'UNKNOWN'}`,
      },
    })),
  };
}

export function placeFeatures(places: (Port | Chokepoint)[]): FeatureCollection<Point> {
  return {
    type: 'FeatureCollection',
    features: places.map(({ name, lat, lon }) => ({
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [lon, lat] },
      properties: { name },
    })),
  };
}

const TYPE_LABELS = Object.fromEntries(SIGNAL_TYPES.map((t) => [t.type, t.label]));

/** Signals without a position, such as most news, are only on the Signals page. */
export function signalFeatures(signals: Signal[]): FeatureCollection<Point> {
  return {
    type: 'FeatureCollection',
    features: signals
      .filter((s) => s.lat !== null && s.lon !== null)
      .map(({ type, severity, title, lat, lon, dataOrigin }) => ({
        type: 'Feature',
        geometry: { type: 'Point', coordinates: [lon!, lat!] },
        properties: {
          type,
          severity,
          text: `${TYPE_LABELS[type]}: ${title} (${ORIGIN_LABELS[dataOrigin]})`,
        },
      })),
  };
}

/** The track, extended to where the vessel is now. */
export function trackFeatures(
  track: TrackFeature | undefined,
  vessel: LiveVessel | undefined,
): FeatureCollection<LineString> {
  if (!track?.geometry) return { type: 'FeatureCollection', features: [] };
  const coordinates = [...track.geometry.coordinates];
  if (vessel?.mmsi === track.properties.mmsi) coordinates.push([vessel.lon, vessel.lat]);
  return {
    type: 'FeatureCollection',
    features: [{ type: 'Feature', geometry: { type: 'LineString', coordinates }, properties: {} }],
  };
}

export const SOURCES = ['track', 'signals', 'chokepoints', 'ports', 'vessels'] as const;
export type SourceId = (typeof SOURCES)[number];
/** Ships that lie still are dots, the others arrows. */
export const VESSEL_LAYERS = ['vessels-still', 'vessels'];

/** Half size at the start, one and a half times when close, and larger for longer ships. Unknown counts as 100 metres. */
const LENGTH: ExpressionSpecification = [
  'interpolate',
  ['linear'],
  ['coalesce', ['get', 'lengthM'], 100],
  0,
  0.6,
  400,
  1.2,
];
const byZoom = (far: number, near: number): ExpressionSpecification => [
  'interpolate',
  ['linear'],
  ['zoom'],
  3,
  ['*', far, LENGTH],
  12,
  ['*', near, LENGTH],
];

/** The highest risk is drawn on top. */
const RISK_ORDER: ExpressionSpecification = ['coalesce', ['get', 'riskScore'], -1];

export function riskPaint(colors: MapColors): ExpressionSpecification {
  return [
    'match',
    ['get', 'riskLevel'],
    'LOW',
    colors.riskLow,
    'MEDIUM',
    colors.riskMedium,
    'HIGH',
    colors.riskHigh,
    colors.riskUnknown,
  ];
}

export function overlayLayers(
  colors: MapColors,
  selected: number | undefined,
): LayerSpecification[] {
  const risk = riskPaint(colors);
  const signal = [
    'match',
    ['get', 'type'],
    ...SIGNAL_TYPES.flatMap(({ type }) => [type, colors[type]]),
    colors.label,
  ] as unknown as ExpressionSpecification;
  /** MapLibre leaves out a label that would cover another one. Those of later layers win. */
  const label = (
    id: string,
    source: SourceId,
    color: string,
    more: {
      field?: string;
      minzoom?: number;
      filter?: ExpressionSpecification;
      /** In lines of text, from the middle of the mark */
      offset?: number;
    } = {},
  ): LayerSpecification => ({
    id,
    type: 'symbol',
    source,
    minzoom: more.minzoom ?? 0,
    ...(more.filter && { filter: more.filter }),
    layout: {
      'text-field': ['get', more.field ?? 'name'],
      'text-font': ['Noto Sans Regular'],
      'text-size': 12,
      'text-variable-anchor': ['top', 'bottom', 'left', 'right'],
      'text-radial-offset': more.offset ?? 1.1,
      'text-padding': 8,
    },
    paint: { 'text-color': color, 'text-halo-color': colors.outline, 'text-halo-width': 1.5 },
  });
  return [
    {
      id: 'chokepoints',
      type: 'circle',
      source: 'chokepoints',
      paint: {
        'circle-radius': 14,
        'circle-color': colors.CHOKEPOINT,
        'circle-opacity': 0.12,
        'circle-stroke-color': colors.CHOKEPOINT,
        'circle-stroke-width': 1,
        'circle-stroke-opacity': 0.6,
      },
    },
    {
      id: 'signals',
      type: 'circle',
      source: 'signals',
      layout: { 'circle-sort-key': ['get', 'severity'] },
      paint: {
        'circle-color': signal,
        'circle-opacity': 0.18,
        'circle-radius': ['+', 7, ['*', 15, ['get', 'severity']]],
        'circle-stroke-color': signal,
        'circle-stroke-width': 1,
      },
    },
    {
      id: 'signal-shapes',
      type: 'symbol',
      source: 'signals',
      layout: {
        'icon-image': ['concat', 'signal-', ['get', 'type']],
        'icon-size': 0.45,
        'icon-allow-overlap': true,
        'icon-ignore-placement': true,
        'symbol-sort-key': ['get', 'severity'],
      },
      paint: { 'icon-color': signal },
    },
    {
      id: 'track',
      type: 'line',
      source: 'track',
      layout: { 'line-cap': 'round', 'line-join': 'round' },
      paint: { 'line-color': colors.accent, 'line-width': 2.5 },
    },
    {
      id: 'ports',
      type: 'circle',
      source: 'ports',
      paint: {
        'circle-radius': 4,
        'circle-color': colors.outline,
        'circle-stroke-color': colors.label,
        'circle-stroke-width': 2,
      },
    },
    label('ports-label', 'ports', colors.label, { minzoom: 4.5 }),
    label('chokepoints-label', 'chokepoints', colors.CHOKEPOINT, { minzoom: 2.5, offset: 1.6 }),
    label('vessels-label', 'vessels', colors.text, { field: 'label', minzoom: 8 }),
    {
      id: 'vessels-still',
      type: 'circle',
      source: 'vessels',
      filter: ['!', ['get', 'moving']],
      layout: { 'circle-sort-key': RISK_ORDER },
      paint: {
        'circle-color': risk,
        'circle-radius': byZoom(5, 9),
        'circle-stroke-color': colors.outline,
        'circle-stroke-width': 1,
      },
    },
    {
      id: 'vessels',
      type: 'symbol',
      source: 'vessels',
      filter: ['get', 'moving'],
      layout: {
        'icon-image': 'ship',
        'icon-rotate': ['get', 'cog'],
        'icon-rotation-alignment': 'map',
        'icon-size': byZoom(0.85, 1.5),
        'icon-allow-overlap': true,
        'icon-ignore-placement': true,
        'symbol-sort-key': RISK_ORDER,
      },
      paint: {
        'icon-color': risk,
        'icon-halo-color': colors.outline,
        'icon-halo-width': 1.5,
      },
    },
    // The word beside the red, at every zoom
    label('high-label', 'vessels', colors.text, {
      field: 'label',
      filter: ['==', ['get', 'riskLevel'], 'HIGH'],
    }),
    {
      id: 'selected',
      type: 'circle',
      source: 'vessels',
      filter: ['==', ['get', 'mmsi'], selected ?? -1],
      paint: {
        'circle-radius': ['interpolate', ['linear'], ['zoom'], 3, 14, 12, 24],
        'circle-opacity': 0,
        'circle-stroke-color': colors.accent,
        'circle-stroke-width': 2.5,
      },
    },
  ];
}
