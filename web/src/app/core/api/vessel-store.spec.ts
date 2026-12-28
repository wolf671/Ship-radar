import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeEventSource, mapVessel, update } from '../../testing/fakes';
import { Area } from './area';
import { VesselStore } from './vessel-store';

// The view with half of its size on every side
const VIEW: Area = [60, 0, 80, 20];
const URL = '/api/v1/vessels/map?bbox=50,-10,90,30';

describe('VesselStore', () => {
  let store: VesselStore;
  let http: HttpTestingController;

  const settle = async () => {
    TestBed.tick();
    await vi.advanceTimersByTimeAsync(0);
    TestBed.tick();
  };
  const answer = async (...items: ReturnType<typeof mapVessel>[]) => {
    http.expectOne(URL).flush(items);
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
    store.show(VIEW);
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
    await answer(mapVessel(1));
    expect(store.vessels()[0]).toMatchObject({ name: 'SHIP 1', lengthM: 200, lat: 5 });

    FakeEventSource.latest.send('positions', [update(1, { lat: 6, riskLevel: 'HIGH' })]);
    expect(store.vessels()).toHaveLength(1);
    expect(store.vessels()[0]).toMatchObject({
      name: 'SHIP 1',
      lengthM: 200,
      lat: 6,
      riskLevel: 'HIGH',
    });
  });

  it('loads the vessels when the stream is not available', async () => {
    FakeEventSource.latest.fail();
    await settle();
    await answer(mapVessel(1));
    expect(store.vessels()).toHaveLength(1);
  });

  it('reloads once for a new vessel, at most every 30 seconds', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(mapVessel(1));

    FakeEventSource.latest.send('positions', [update(2)]);
    await settle();
    expect(store.vessels().map((v) => v.name)).toEqual(['SHIP 1', null]);
    http.expectNone(URL);

    await vi.advanceTimersByTimeAsync(30_000);
    await settle();
    // Still not in the answer, which must not start a loop
    await answer(mapVessel(1));
    await vi.advanceTimersByTimeAsync(30_000);
    await settle();
    http.expectNone(URL);
  });

  it('keeps the vessels when a reload fails, and ignores updates older than the snapshot', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(mapVessel(1));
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
    await answer(mapVessel(1));
    expect(store.vessels()[0].lat).toBe(5);
  });

  it('loads another area only when the view leaves the loaded one', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(mapVessel(1));

    store.show([70, 10, 90, 30]);
    await settle();
    http.expectNone(() => true);

    // At once, although the last request is less than 30 seconds old. The old ships stay until the answer.
    store.show([100, 0, 120, 20]);
    await settle();
    expect(store.vessels()).toHaveLength(1);
    http.expectOne('/api/v1/vessels/map?bbox=90,-10,130,30').flush([mapVessel(2, { lon: 110 })]);
    await settle();
    expect(store.vessels().map((v) => v.mmsi)).toEqual([2]);
  });

  it('counts only the ships in view, and loads a smaller area after zooming in', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(mapVessel(1, { lat: 10, lon: 70 }), mapVessel(2, { lat: 10, lon: 85 }));
    expect(store.vessels()).toHaveLength(2);
    expect(store.inView().map((v) => v.mmsi)).toEqual([1]);

    store.show([69, 9, 71, 11]);
    await settle();
    http
      .expectOne('/api/v1/vessels/map?bbox=68,8,72,12')
      .flush([mapVessel(1, { lat: 10, lon: 70 })]);
    await settle();
    expect(store.vessels()).toHaveLength(1);
  });

  it('ignores ships of the stream that are far away', async () => {
    FakeEventSource.latest.open();
    await settle();
    await answer(mapVessel(1));
    FakeEventSource.latest.send('positions', [update(2, { lat: 60, lon: 25 })]);
    await settle();
    await vi.advanceTimersByTimeAsync(30_000);
    await settle();
    expect(store.vessels().map((v) => v.mmsi)).toEqual([1]);
    http.expectNone(() => true);
  });

  it('says so when nothing could be loaded', async () => {
    FakeEventSource.latest.open();
    await settle();
    http.expectOne(URL).flush('', { status: 502, statusText: 'Bad Gateway' });
    await settle();
    expect([store.loaded(), store.failed()]).toEqual([false, true]);
  });
});
