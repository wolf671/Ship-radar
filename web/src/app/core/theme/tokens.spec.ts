import { describe, expect, it } from 'vitest';
// @ts-expect-error TypeScript does not know files that the build loads as text
import source from '../../../styles/tokens.scss' with { loader: 'text' };

const [dark, light] = (source as string)
  .split(":root[data-theme='light']")
  .map(
    (block) =>
      new Map(
        [...block.matchAll(/--([\w-]+): (#[0-9a-f]{6});/g)].map(([, name, hex]) => [name, hex]),
      ),
  );

function luminance(hex: string): number {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}
function contrast(a: string, b: string): number {
  const [low, high] = [luminance(a), luminance(b)].sort((x, y) => x - y);
  return (high + 0.05) / (low + 0.05);
}

/** What is written on what. */
const PAIRS: [text: string[], on: string[]][] = [
  [
    ['text', 'muted', 'accent'],
    ['bg', 'surface', 'raised'],
  ],
  [
    ['risk-high', 'risk-medium', 'risk-low', 'risk-unknown'],
    ['bg', 'surface'],
  ],
  [['on-risk'], ['risk-high', 'risk-medium', 'risk-low', 'risk-unknown']],
  [['on-accent'], ['accent']],
  [['surface'], ['text']],
  [['text', 'map-label', 'signal-chokepoint'], ['map-outline']],
];
const cases = Object.entries({ dark, light }).flatMap(([theme, tokens]) =>
  PAIRS.flatMap(([texts, backs]) =>
    texts.flatMap((text) => backs.map((on) => ({ theme, text, on, tokens }))),
  ),
);

describe('tokens', () => {
  it.each(cases)('$theme: $text on $on can be read', ({ text, on, tokens }) => {
    expect(contrast(tokens.get(text)!, tokens.get(on)!)).toBeGreaterThanOrEqual(4.5);
  });

  it('has the same colours in both themes', () => {
    expect([...light.keys()].sort()).toEqual([...dark.keys()].sort());
  });
});
