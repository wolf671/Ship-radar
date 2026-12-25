import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeEventSource, summary, update } from '../../testing/fakes';
import { VesselStore } from './vessel-store';

const URL = '/api/v1/vessels?limit=2000';

describe('VesselStore', () => {
  let store: VesselStore;
  let http: HttpTestingController;

  const settle = async () => {
    TestBed.tick();
    await vi.advanceTimersByTimeAsync(0);
    TestBed.tick();
  };
  const answer = async (...items: ReturnType<typeof summary>[]) => {
    http.expectOne(URL).flush({ items, total: items.length, limit: 2000, offset: 0 });
    await settle();
  };

  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal('EventSource', FakeEventSource);
    FakeEventSource.instances = [];
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(VesselStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('loads the vessels after the stream opened, then moves them with the stream', async () => {
    await settle();
    http.expectNone(URL);

    FakeEventSource.latest.open();
    await settle();
    await answer(summary(1));
    expect(store.vessels()[0]).toMatchObject({ name: 'SHIP 1', lengthM: 200, lat: 5 });

    FakeEventSource.latest.send('positions', [update(1, { lat: 6, riskLevel: 'HIGH' })]);
    expect(store.vessels()).toHaveLength(1);
    expect(store.vessels()[0]).toMatchObject({
      name: 'SHIP 1',
      lengthM: 200,
      lat: 6,
      riskLevel: 'HIGH',
    });
    expect(store.hasSimulated()).toBe(true);
  });

  it('loads the vessels when the stream is not available', async () => {
    FakeEventSource.latest.fail();
    await settle();
    await answer(summary(1));
    expect(store.vessels()).toHaveLength(1);
  });

  it('reloads once for a new vessel, at most every 30 seconds', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(summary(1));

    FakeEventSource.latest.send('positions', [update(2)]);
    await settle();
    expect(store.vessels().map((v) => v.name)).toEqual(['SHIP 1', null]);
    http.expectNone(URL);

    await vi.advanceTimersByTimeAsync(30_000);
    await settle();
    // Still not in the answer, which must not start a loop
    await answer(summary(1));
    await vi.advanceTimersByTimeAsync(30_000);
    await settle();
    http.expectNone(URL);
  });

  it('keeps the vessels when a reload fails, and ignores updates older than the snapshot', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(summary(1));
    FakeEventSource.latest.send('positions', [update(1, { lat: 6 })]);

    await vi.advanceTimersByTimeAsync(30_000);
    FakeEventSource.latest.open();
    await settle();
    http.expectOne(URL).flush('', { status: 502, statusText: 'Bad Gateway' });
    await settle();
    expect(store.vessels()).toHaveLength(1);
    expect(store.failed()).toBe(false);

    await vi.advanceTimersByTimeAsync(30_000);
    FakeEventSource.latest.open();
    await settle();
    await answer(summary(1));
    expect(store.vessels()[0].lat).toBe(5);
  });

  it('says so when nothing could be loaded', async () => {
    FakeEventSource.latest.open();
    await settle();
    http.expectOne(URL).flush('', { status: 502, statusText: 'Bad Gateway' });
    await settle();
    expect([store.loaded(), store.failed()]).toEqual([false, true]);
  });
});
