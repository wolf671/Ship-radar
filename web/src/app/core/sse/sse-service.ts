import { DestroyRef, inject, Injectable, signal } from '@angular/core';
import { Alert, VesselUpdate } from '../api/models';

export type StreamState = 'connecting' | 'open' | 'reconnecting';

export interface ReceivedUpdate extends VesselUpdate {
  receivedAt: number;
}

const URL = '/api/v1/stream/vessels';
const FIRST_RETRY_MS = 2000;
const MAX_RETRY_MS = 30_000;
/** The server sends a heartbeat every 15 seconds. Silence for longer means that the connection is dead. */
const SILENCE_MS = 40_000;
const MAX_ALERTS = 50;

/**
 * The live stream. EventSource gives up after an HTTP error, for example while backend restarts, and does not notice a
 * dead connection, so this class reconnects itself.
 */
@Injectable({ providedIn: 'root' })
export class SseService {
  private readonly currentState = signal<StreamState>('connecting');
  private readonly openCount = signal(0);
  private readonly received = signal<readonly Alert[]>([]);
  private readonly latest = signal<ReadonlyMap<number, ReceivedUpdate>>(new Map());

  readonly state = this.currentState.asReadonly();
  /** How often the stream was opened. More than 1 means that events may have been missed. */
  readonly opens = this.openCount.asReadonly();
  /** The latest update per vessel. A map, because a signal would skip events that arrive close together. */
  readonly updates = this.latest.asReadonly();

  /** The alerts since the page opened, newest first. A list, for the same reason. */
  readonly alerts = this.received.asReadonly();

  private source?: EventSource;
  private timer?: ReturnType<typeof setTimeout>;
  private retryMs = FIRST_RETRY_MS;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.close());
    this.connect();
  }

  private connect(): void {
    const source = new EventSource(URL);
    this.source = source;
    this.expectEvent();
    source.addEventListener('open', () => {
      this.retryMs = FIRST_RETRY_MS;
      this.currentState.set('open');
      this.openCount.update((n) => n + 1);
      this.expectEvent();
    });
    source.addEventListener('heartbeat', () => this.expectEvent());
    source.addEventListener('positions', (event: MessageEvent<string>) => {
      this.expectEvent();
      this.merge(JSON.parse(event.data) as VesselUpdate[]);
    });
    source.addEventListener('alert', (event: MessageEvent<string>) => {
      this.expectEvent();
      const alert = JSON.parse(event.data) as Alert;
      this.received.update((alerts) => [alert, ...alerts].slice(0, MAX_ALERTS));
    });
    source.addEventListener('error', () => this.reconnect());
  }

  private merge(updates: VesselUpdate[]): void {
    const receivedAt = Date.now();
    this.latest.update((previous) => {
      const next = new Map(previous);
      for (const update of updates) next.set(update.mmsi, { ...update, receivedAt });
      return next;
    });
  }

  private expectEvent(): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.reconnect(), SILENCE_MS);
  }

  private reconnect(): void {
    this.close();
    this.currentState.set('reconnecting');
    this.timer = setTimeout(() => this.connect(), this.retryMs);
    this.retryMs = Math.min(this.retryMs * 2, MAX_RETRY_MS);
  }

  private close(): void {
    clearTimeout(this.timer);
    this.source?.close();
  }
}
