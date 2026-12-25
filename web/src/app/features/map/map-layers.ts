import type { FeatureCollection, LineString, Point } from 'geojson';
import type { ExpressionSpecification, LayerSpecification } from 'maplibre-gl';
import { Chokepoint, Port, Signal, TrackFeature } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { RISK_COLORS, UNKNOWN_COLOR } from '../../shared/risk-colors';
import { SIGNAL_TYPES } from '../../shared/signals';
import { ORIGIN_LABELS } from '../../shared/ui/origin-badge';

export function vesselFeatures(vessels: LiveVessel[]): FeatureCollection<Point> {
  return {
    type: 'FeatureCollection',
    features: vessels.map(({ mmsi, lat, lon, lengthM, riskLevel, riskScore }) => ({
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [lon, lat] },
      properties: { mmsi, lengthM, riskLevel, riskScore },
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

/** Signals without a position, such as most news, are only on the Signals page. */
export function signalFeatures(signals: Signal[]): FeatureCollection<Point> {
  return {
    type: 'FeatureCollection',
    features: signals
      .filter((s) => s.lat !== null && s.lon !== null)
      .map(({ type, severity, title, lat, lon, dataOrigin }) => ({
        type: 'Feature',
        geometry: { type: 'Point', coordinates: [lon!, lat!] },
        properties: { type, severity, text: `${title} (${ORIGIN_LABELS[dataOrigin]})` },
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

export const VESSEL_COLOR: ExpressionSpecification = [
  'match',
  ['get', 'riskLevel'],
  'LOW',
  RISK_COLORS.LOW,
  'MEDIUM',
  RISK_COLORS.MEDIUM,
  'HIGH',
  RISK_COLORS.HIGH,
  UNKNOWN_COLOR,
];

const SIGNAL_COLOR = [
  'match',
  ['get', 'type'],
  ...SIGNAL_TYPES.flatMap(({ type, color }) => [type, color]),
  UNKNOWN_COLOR,
] as unknown as ExpressionSpecification;

/** 4 pixels for the smallest vessel, 10 for one of 400 metres. An unknown length counts as 100 metres. */
const RADIUS: ExpressionSpecification = [
  'interpolate',
  ['linear'],
  ['coalesce', ['get', 'lengthM'], 100],
  0,
  4,
  400,
  10,
];

export const SOURCES = ['track', 'signals', 'chokepoints', 'ports', 'vessels'] as const;
export type SourceId = (typeof SOURCES)[number];

export function overlayLayers(selected: number | undefined): LayerSpecification[] {
  const label = (id: 'ports' | 'chokepoints', color: string): LayerSpecification => ({
    id: `${id}-label`,
    type: 'symbol',
    source: id,
    layout: {
      'text-field': ['get', 'name'],
      'text-font': ['Noto Sans Regular'],
      'text-size': 12,
      'text-anchor': 'top',
      'text-offset': [0, 0.8],
      'text-optional': true,
    },
    paint: { 'text-color': color, 'text-halo-color': '#fff', 'text-halo-width': 1.5 },
  });
  return [
    {
      id: 'chokepoints',
      type: 'circle',
      source: 'chokepoints',
      paint: {
        'circle-radius': 16,
        'circle-color': '#6a1b9a',
        'circle-opacity': 0.15,
        'circle-stroke-color': '#6a1b9a',
        'circle-stroke-width': 1.5,
      },
    },
    {
      id: 'signals',
      type: 'circle',
      source: 'signals',
      layout: { 'circle-sort-key': ['get', 'severity'] },
      paint: {
        'circle-color': SIGNAL_COLOR,
        'circle-opacity': 0.3,
        'circle-radius': ['+', 5, ['*', 15, ['get', 'severity']]],
        'circle-stroke-color': SIGNAL_COLOR,
        'circle-stroke-width': 1.5,
      },
    },
    {
      id: 'track',
      type: 'line',
      source: 'track',
      paint: { 'line-color': '#1565c0', 'line-width': 2.5 },
    },
    {
      id: 'ports',
      type: 'circle',
      source: 'ports',
      paint: {
        'circle-radius': 5,
        'circle-color': '#fff',
        'circle-stroke-color': '#0d47a1',
        'circle-stroke-width': 3,
      },
    },
    label('chokepoints', '#6a1b9a'),
    label('ports', '#0d47a1'),
    {
      id: 'vessels',
      type: 'circle',
      source: 'vessels',
      // The highest risk is drawn on top
      layout: { 'circle-sort-key': ['coalesce', ['get', 'riskScore'], -1] },
      paint: {
        'circle-color': VESSEL_COLOR,
        'circle-radius': ['interpolate', ['linear'], ['zoom'], 3, RADIUS, 12, ['*', 2, RADIUS]],
        'circle-stroke-color': '#fff',
        'circle-stroke-width': 1,
      },
    },
    {
      id: 'selected',
      type: 'circle',
      source: 'vessels',
      filter: ['==', ['get', 'mmsi'], selected ?? -1],
      paint: {
        'circle-radius': ['interpolate', ['linear'], ['zoom'], 3, 14, 12, 24],
        'circle-opacity': 0,
        'circle-stroke-color': '#1565c0',
        'circle-stroke-width': 3,
      },
    },
  ];
}
