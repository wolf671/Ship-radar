import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { loadOnlineStyle } from './basemap';

const CONFIG = { mapStyleUrl: 'https://map.test/style', mapStyleTimeoutMs: 50 };
const STYLE = {
  version: 8,
  sources: { tiles: { type: 'vector', url: 'https://map.test/tiles' } },
  layers: [],
};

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
    fetchMock.mockImplementation(() => Promise.resolve(Response.json(STYLE)));
    expect(await loadOnlineStyle(CONFIG)).toEqual(STYLE);
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      'https://map.test/style',
      'https://map.test/tiles',
    ]);
  });

  it('gives up when the style does not answer in time', async () => {
    fetchMock.mockImplementation(never);
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
  });

  it('gives up when only the tiles do not answer', async () => {
    fetchMock.mockResolvedValueOnce(Response.json(STYLE)).mockImplementation(never);
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
  });

  it('gives up without network or on an HTTP error', async () => {
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'));
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
    fetchMock.mockResolvedValueOnce(new Response('', { status: 503 }));
    expect(await loadOnlineStyle(CONFIG)).toBeNull();
  });
});
