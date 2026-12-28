import { computed, Injectable, signal } from '@angular/core';

export type Theme = 'dark' | 'light';

/** Tokens of src/styles/tokens.scss that the map needs as real colours: WebGL cannot read CSS variables. */
const MAP_TOKENS = {
  riskHigh: '--risk-high',
  riskMedium: '--risk-medium',
  riskLow: '--risk-low',
  riskUnknown: '--risk-unknown',
  CHOKEPOINT: '--signal-chokepoint',
  CONGESTION: '--signal-congestion',
  WEATHER: '--signal-weather',
  DISASTER: '--signal-disaster',
  NEWS: '--signal-news',
  accent: '--accent',
  text: '--text',
  water: '--map-water',
  land: '--map-land',
  detail: '--map-detail',
  line: '--map-line',
  label: '--map-label',
  outline: '--map-outline',
} as const;
export type MapColors = Record<keyof typeof MAP_TOKENS, string>;

const KEY = 'theme';

/** Dark unless the user chose light. The choice is remembered in this browser. */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly current = signal<Theme>(stored());
  readonly theme = this.current.asReadonly();

  readonly mapColors = computed<MapColors>(() => {
    this.current();
    const style = getComputedStyle(document.documentElement);
    return Object.fromEntries(
      Object.entries(MAP_TOKENS).map(([name, token]) => [
        name,
        style.getPropertyValue(token).trim(),
      ]),
    ) as MapColors;
  });

  constructor() {
    document.documentElement.dataset['theme'] = this.current();
  }

  toggle(): void {
    const next = this.current() === 'dark' ? 'light' : 'dark';
    // First the page, then the signal: mapColors reads the page
    document.documentElement.dataset['theme'] = next;
    this.current.set(next);
    try {
      localStorage.setItem(KEY, next);
    } catch {
      // Storage is switched off, so the choice lasts until the page closes
    }
  }
}

function stored(): Theme {
  try {
    return localStorage.getItem(KEY) === 'light' ? 'light' : 'dark';
  } catch {
    return 'dark';
  }
}
