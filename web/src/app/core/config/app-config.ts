import { computed, Injectable, signal } from '@angular/core';

export interface AppConfig {
  mapStyleUrl: string;
  mapStyleTimeoutMs: number;
}

const DEFAULTS: AppConfig = {
  mapStyleUrl: 'https://tiles.openfreemap.org/styles/liberty',
  mapStyleTimeoutMs: 5000,
};

/** Settings from /assets/config.json, so they can change without a new build. */
@Injectable({ providedIn: 'root' })
export class ConfigService {
  private readonly loaded = signal<Partial<AppConfig>>({});

  readonly config = computed<AppConfig>(() => ({ ...DEFAULTS, ...this.loaded() }));

  /** Never fails: without the file the defaults apply. */
  async load(): Promise<void> {
    try {
      const response = await fetch('/assets/config.json');
      if (response.ok) this.loaded.set(await response.json());
    } catch (error) {
      console.warn('config.json could not be read, using the defaults', error);
    }
  }
}
