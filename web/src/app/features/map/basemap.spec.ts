import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { SourceSpecification, StyleSpecification } from 'maplibre-gl';
import { MapColors } from '../../core/theme/theme-service';
import { validateStyleMin } from '@maplibre/maplibre-gl-style-spec';
import { bundledStyle, loadOnlineStyle, recolor } from './basemap';
import { overlayLayers, SOURCES } from './map-layers';

const CONFIG = { mapStyleUrl: 'https://map.test/style', mapStyleTimeoutMs: 50 };
const STYLE = {
  version: 8,
  sources: { tiles: { type: 'vector', url: 'https://map.test/tiles' } },
  layers: [],
};
const INDEX = { tiles: ['https://map.test/{z}/{x}/{y}.pbf'] };

/** Like the real fetch: fails when the signal fires. */
function never(_: string, { signal }: RequestInit): Promise<Response> {
  return new Promise((_, reject) =>
    signal!.addEventListener('abort', () => reject(signal!.reason as Error)),
  );
}

describe('loadOnlineStyle', () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
    vi.spyOn(console, 'warn').mockImplementation(() => undefined);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('returns the style when its tiles answer too', async () => {
    fetchMock
      .mockResolvedValueOnce(Response.json(STYLE))
      .mockResolvedValueOnce(Response.json(INDEX))
      .mockResolvedValueOnce(new Response('tile'));
    expect(await loadOnlineStyle(CONFIG)).toEqual(STYLE);
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      'https://map.test/style',
      'https://map.test/tiles',
      'https://map.test/0/0/0.pbf',
    ]);
  });

  it('gives up when the style does not answer in time', async () => {
    fetchMock.mockImplementation(never);
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
  });

  it('gives up when only the tiles do not answer', async () => {
    fetchMock
      .mockResolvedValueOnce(Response.json(STYLE))
      .mockResolvedValueOnce(Response.json(INDEX))
      .mockImplementation(never);
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
  });

  it('gives up without network or on an HTTP error', async () => {
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'));
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
    fetchMock.mockResolvedValueOnce(new Response('', { status: 503 }));
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
  });
});

describe('recolor', () => {
  it('gives the online map the colours of the page', () => {
    const layer = (type: string, from?: string) => ({ id: type, type, 'source-layer': from });
    const style = {
      ...STYLE,
      layers: [
        layer('background'),
        layer('fill', 'water'),
        layer('fill', 'landuse'),
        layer('line', 'boundary'),
        layer('symbol', 'place'),
      ],
    } as unknown as StyleSpecification;
    const colors = { water: 'w', land: 'l', detail: 'd', line: 'b', label: 't', outline: 'o' };
    const paints = recolor(style, colors as MapColors).layers.map((l) => l.paint);
    // Strict: MapLibre refuses a style with an undefined colour
    expect(paints).toStrictEqual([
      { 'background-color': 'l' },
      { 'fill-color': 'w', 'fill-outline-color': 'w' },
      { 'fill-color': 'd', 'fill-outline-color': 'd' },
      { 'line-color': 'b' },
      { 'text-color': 't', 'text-halo-color': 'o' },
    ]);
  });
});

it('MapLibre accepts the bundled map with all layers on top', () => {
  const colors = new Proxy({} as MapColors, { get: () => '#123456' });
  const style = bundledStyle(colors);
  const empty: SourceSpecification = {
    type: 'geojson',
    data: { type: 'FeatureCollection', features: [] },
  };
  const full = {
    ...style,
    glyphs: '/{fontstack}/{range}.pbf',
    sources: { ...style.sources, ...Object.fromEntries(SOURCES.map((id) => [id, empty])) },
    layers: [...style.layers, ...overlayLayers(colors, 1)],
  };
  expect(validateStyleMin(full).map((e) => e.message)).toEqual([]);
});
