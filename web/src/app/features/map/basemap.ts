import type { StyleSpecification } from 'maplibre-gl';
import { AppConfig } from '../../core/config/app-config';

/** Works without network access. Land: Natural Earth 1:110m, public domain. */
export function bundledStyle(): StyleSpecification {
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
      { id: 'ocean', type: 'background', paint: { 'background-color': '#b8d4e3' } },
      { id: 'land', type: 'fill', source: 'land', paint: { 'fill-color': '#eef0e6' } },
      { id: 'coast', type: 'line', source: 'land', paint: { 'line-color': '#8a9a8f' } },
    ],
  };
}

/**
 * The online style, or null when it does not load in time. Also asks for the tile index, because a style without tiles is
 * an empty map.
 */
export async function loadOnlineStyle(config: AppConfig): Promise<StyleSpecification | null> {
  const signal = AbortSignal.timeout(config.mapStyleTimeoutMs);
  // no-store: a cached answer would hide that the network is gone
  const load = async <T>(url: string): Promise<T> => {
    const response = await fetch(url, { signal, cache: 'no-store' });
    if (!response.ok) throw new Error(`${url} answered ${response.status}`);
    return response.json();
  };
  try {
    const style = await load<StyleSpecification>(config.mapStyleUrl);
    for (const source of Object.values(style.sources)) {
      if (source.type === 'vector' && source.url) await load(source.url);
    }
    return style;
  } catch (error) {
    console.warn('The online map did not load, using the bundled one', error);
    return null;
  }
}
