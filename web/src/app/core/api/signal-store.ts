import { computed, DestroyRef, inject, Injectable } from '@angular/core';
import { ApiClient } from './api-client';

const RELOAD_MS = 15_000;

/** The current signals. Loads them again every 15 seconds once a page has asked for them. */
@Injectable({ providedIn: 'root' })
export class SignalStore {
  private readonly resource = inject(ApiClient).activeSignals();

  readonly signals = computed(() => (this.resource.hasValue() ? this.resource.value().items : []));
  /** Can be more than are loaded. */
  readonly total = computed(() => (this.resource.hasValue() ? this.resource.value().total : 0));
  readonly loading = computed(() => this.resource.isLoading() && !this.resource.hasValue());
  readonly failed = computed(() => this.resource.error() !== undefined);

  /** The user asks again after a failure. */
  retry(): void {
    this.resource.reload();
  }

  constructor() {
    const timer = setInterval(() => this.resource.reload(), RELOAD_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }
}
