import type { LayerSpecification, StyleSpecification } from 'maplibre-gl';
import { AppConfig } from '../../core/config/app-config';
import { MapColors } from '../../core/theme/theme-service';

/** Works without network access. Land: Natural Earth 1:110m, public domain. */
export function bundledStyle(colors: MapColors): StyleSpecification {
  return {
    version: 8,
    sources: {
      land: {
        type: 'geojson',
        // Absolute, because the map worker resolves it from its own address
        data: new URL('/assets/geo/ne_110m_land.geojson', document.baseURI).href,
      },
    },
    layers: [
      { id: 'ocean', type: 'background', paint: { 'background-color': colors.water } },
      { id: 'land', type: 'fill', source: 'land', paint: { 'fill-color': colors.land } },
      { id: 'coast', type: 'line', source: 'land', paint: { 'line-color': colors.line } },
    ],
  };
}

/** The online style in the colours of the page, so that both maps and both themes look alike. */
export function recolor(style: StyleSpecification, colors: MapColors): StyleSpecification {
  return { ...style, layers: style.layers.map((layer) => recolorLayer(layer, colors)) };
}

function recolorLayer(layer: LayerSpecification, colors: MapColors): LayerSpecification {
  const from = 'source-layer' in layer ? layer['source-layer'] : undefined;
  const water = from === 'water' || from === 'waterway';
  const paint = (values: object) =>
    ({ ...layer, paint: { ...layer.paint, ...values } }) as LayerSpecification;
  switch (layer.type) {
    case 'background':
      return paint({ 'background-color': colors.land });
    case 'fill': {
      const color = water ? colors.water : colors.detail;
      return paint({ 'fill-color': color, 'fill-outline-color': color });
    }
    case 'line':
      return paint({
        'line-color': water ? colors.water : from === 'boundary' ? colors.line : colors.detail,
      });
    case 'symbol':
      return paint({ 'text-color': colors.label, 'text-halo-color': colors.outline });
    default:
      return layer;
  }
}

/**
 * The online style, or null when it does not load in time. Also asks for the tile of the whole world, because without
 * tiles the sea has the colour of land.
 */
export async function loadOnlineStyle(config: AppConfig): Promise<StyleSpecification | null> {
  const signal = AbortSignal.timeout(config.mapStyleTimeoutMs);
  // no-store: a cached answer would hide that the network is gone
  const get = async (url: string) => {
    const response = await fetch(url, { signal, cache: 'no-store' });
    if (!response.ok) throw new Error(`${url} answered ${response.status}`);
    return response;
  };
  try {
    const style = (await (await get(config.mapStyleUrl)).json()) as StyleSpecification;
    for (const source of Object.values(style.sources)) {
      if (source.type !== 'vector' || !source.url) continue;
      const { tiles } = (await (await get(source.url)).json()) as { tiles: string[] };
      await (await get(tiles[0].replace(/{[zxy]}/g, '0'))).arrayBuffer();
    }
    return style;
  } catch (error) {
    console.warn('The online map did not load, using the bundled one', error);
    return null;
  }
}
