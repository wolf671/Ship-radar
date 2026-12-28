import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { Signal } from '../../core/api/models';
import { creditedSources, sourceState } from '../../shared/signals';
import { riskSignal } from '../../testing/fakes';
import { signalFeatures } from '../map/map-layers';
import { SignalsPage } from './signals-page';

describe('signals', () => {
  let fixture: ComponentFixture<SignalsPage>;
  const element = () => fixture.nativeElement as HTMLElement;
  const text = () => element().textContent!.replace(/\s+/g, ' ');

  const show = async (items: Signal[], total = items.length) => {
    fixture = TestBed.createComponent(SignalsPage);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/signals?active=true&limit=1000')
      .flush({ items, total, limit: 1000, offset: 0 });
    await fixture.whenStable();
  };

  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }),
  );

  it('shows origin, place and the day the data covers', async () => {
    await show([
      riskSignal(1, {
        type: 'CHOKEPOINT',
        severity: 1,
        relatedChokepoint: 'hormuz',
        asOf: '2026-12-20',
        dataOrigin: 'REPLAY',
      }),
    ]);
    expect(text()).toMatch(/Chokepoints\s*REPLAY\s*Signal 1\s*100%\s*hormuz\s*As of Dec 20, 2026/);
  });

  it('shows untrusted titles as text and never links to a script', async () => {
    await show([
      riskSignal(1, { title: '<img src=x onerror=alert(1)>', url: 'javascript:alert(1)' }),
      riskSignal(2, { url: 'https://news.example/a' }),
    ]);
    expect(element().querySelector('td img')).toBeNull();
    expect(text()).toContain('<img src=x onerror=alert(1)>');
    const [bad, good] = element().querySelectorAll<HTMLAnchorElement>('td a');
    expect(bad.href).toMatch(/^unsafe:/);
    expect(good.href).toBe('https://news.example/a');
    expect(good.rel).toContain('noopener');
  });

  it('filters by type', async () => {
    await show([riskSignal(1), riskSignal(2, { type: 'WEATHER' })]);
    const weather = [...element().querySelectorAll<HTMLElement>('.chip')].find((b) =>
      b.textContent!.includes('Weather'),
    )!;
    weather.click();
    await fixture.whenStable();
    expect(text()).toContain('Signal 2');
    expect(text()).not.toContain('Signal 1');
  });

  it('says when nothing is valid, and when not everything is loaded', async () => {
    await show([]);
    expect(text()).toContain('Nothing is valid now');
    TestBed.resetTestingModule().configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    await show([riskSignal(1)], 1500);
    expect(text()).toContain('Only the 1 most severe of 1500');
  });

  it('credits real sources only', () => {
    expect(
      creditedSources([
        riskSignal(1, { dataOrigin: 'SYNTHETIC' }),
        riskSignal(2, { source: 'gdacs', dataOrigin: 'REPLAY' }),
        riskSignal(3, { source: 'ais', dataOrigin: 'SIMULATED' }),
      ]),
    ).toEqual(['gdacs']);
    expect(
      creditedSources([riskSignal(1, { source: 'ais', dataOrigin: 'LIVE_DIGITRAFFIC' })]),
    ).toEqual(['ais']);
    expect(creditedSources([riskSignal(1, { source: 'ais' })])).toEqual(['ais-openwaters']);
  });

  it('puts signals with a position on the map, with their origin', () => {
    const { features } = signalFeatures([
      riskSignal(1),
      riskSignal(2, { lat: 0, lon: 5, dataOrigin: 'SYNTHETIC' }),
    ]);
    expect(features).toHaveLength(1);
    expect(features[0].geometry.coordinates).toEqual([5, 0]);
    expect(features[0].properties?.['text']).toBe('News: Signal 2 (SYNTHETIC)');
  });

  it('a source is down from an error until the next success', () => {
    const status = { source: 's', lastError: null, recordsLastRun: null };
    const [early, late] = ['2026-12-25T10:00:00Z', '2026-12-25T11:00:00Z'];
    expect(sourceState({ ...status, lastSuccessAt: early, lastErrorAt: late })).toBe('down');
    expect(sourceState({ ...status, lastSuccessAt: late, lastErrorAt: early })).toBe('up');
    expect(sourceState({ ...status, lastSuccessAt: null, lastErrorAt: null })).toBe('unknown');
  });
});
