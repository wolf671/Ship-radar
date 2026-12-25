import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeEventSource, update } from '../../testing/fakes';
import { SseService } from './sse-service';

describe('SseService', () => {
  let stream: SseService;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal('EventSource', FakeEventSource);
    FakeEventSource.instances = [];
    stream = TestBed.inject(SseService);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('keeps every vessel when events arrive close together', () => {
    FakeEventSource.latest.open();
    FakeEventSource.latest.send('positions', [update(1), update(2)]);
    FakeEventSource.latest.send('positions', [update(1, { lat: 11 })]);

    expect(FakeEventSource.latest.url).toBe('/api/v1/stream/vessels');
    expect(stream.state()).toBe('open');
    expect([...stream.updates().values()].map((u) => [u.mmsi, u.lat])).toEqual([
      [1, 11],
      [2, 10],
    ]);
  });

  it('reconnects after an error and waits longer each time', () => {
    FakeEventSource.latest.fail();
    expect(stream.state()).toBe('reconnecting');
    expect(FakeEventSource.instances[0].closed).toBe(true);

    vi.advanceTimersByTime(1999);
    expect(FakeEventSource.instances).toHaveLength(1);
    vi.advanceTimersByTime(1);
    expect(FakeEventSource.instances).toHaveLength(2);

    FakeEventSource.latest.fail();
    vi.advanceTimersByTime(3999);
    expect(FakeEventSource.instances).toHaveLength(2);
    vi.advanceTimersByTime(1);
    expect(FakeEventSource.instances).toHaveLength(3);

    FakeEventSource.latest.open();
    expect([stream.state(), stream.opens()]).toEqual(['open', 1]);
  });

  it('reconnects when the server goes silent, but not while heartbeats arrive', () => {
    FakeEventSource.latest.open();
    vi.advanceTimersByTime(39_000);
    FakeEventSource.latest.send('heartbeat', {});
    vi.advanceTimersByTime(39_000);
    expect(stream.state()).toBe('open');

    vi.advanceTimersByTime(1000);
    expect(stream.state()).toBe('reconnecting');
    expect(FakeEventSource.latest.closed).toBe(true);
  });

  it('closes with the app', () => {
    TestBed.resetTestingModule();
    expect(FakeEventSource.latest.closed).toBe(true);
    vi.advanceTimersByTime(120_000);
    expect(FakeEventSource.instances).toHaveLength(1);
  });
});
