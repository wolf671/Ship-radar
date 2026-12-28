import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { RiskScore, VesselDetail } from '../../core/api/models';
import { stubBrowser, summary, update } from '../../testing/fakes';
import { VesselDrawer } from './vessel-drawer';
import { levelChanges } from './vessel-history';

const DETAIL: VesselDetail = {
  ...summary(999000001, { name: 'DEMO TRADER' }),
  imo: null,
  callSign: null,
  widthM: 32,
  draughtM: 11,
  destination: 'NHAVA SHEVA',
  destLocode: 'INNSA',
  remainingNm: 1234.4,
  simulatedClock: null,
  reportedEta: '2026-12-26T06:30:00Z',
  predictedEta: null,
};

const RISK: RiskScore = {
  ts: '2026-12-25T10:00:00Z',
  riskScore: 81.6,
  riskLevel: 'HIGH',
  components: { news: 0, congestion: 25, speed_drop: 7.5 },
  topReason: 'Port is congested',
  etaHours: 20,
  delayHours: 6,
  etaReasons: [],
  etaModelOrigin: null,
  anomalyFlag: false,
  anomalyReasons: [],
  modelVersion: 'rule-1',
  scorer: 'RULE',
  dataOrigin: 'SYNTHETIC',
};

describe('VesselDrawer', () => {
  let fixture: ComponentFixture<VesselDrawer>;
  const element = () => fixture.nativeElement as HTMLElement;
  const text = () => element().textContent!.replace(/\s+/g, ' ');
  const show = (vessel: VesselDetail | undefined, inputs: Record<string, unknown> = {}) => {
    fixture.componentRef.setInput('vessel', vessel);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    fixture.detectChanges();
  };

  const open = (tab: string) => {
    [...element().querySelectorAll<HTMLElement>('[role=tab]')]
      .find((t) => t.textContent!.trim() === tab)!
      .click();
    fixture.detectChanges();
  };

  beforeEach(() => {
    stubBrowser();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(VesselDrawer);
  });

  afterEach(() => vi.unstubAllGlobals());

  it('shows the vessel before it has a score', () => {
    show(DETAIL);
    expect(text()).toContain('DEMO TRADER');
    expect(text()).toContain('MMSI 999000001');
    expect(text()).toContain('SIMULATED');
    expect(text()).toMatch(/Reported ETA\s*26 Dec, 06:30 UTC/);
    expect(text()).not.toContain('Simulated clock');
    expect(text()).toContain('Predicted ETA Not available');
    expect(text()).toContain('Not scored yet');
    expect(element().querySelector('app-risk-gauge')).toBeNull();
    open('Voyage');
    expect(text()).toContain('NHAVA SHEVA (INNSA)');
    expect(text()).toMatch(/Distance left\s*1,234 nm/);
    open('Why');
    expect(text()).toContain('There is no score to explain yet');
  });

  it('shows the explanation in place of the main reason and says when an AI wrote it', () => {
    const explanation = {
      mmsi: 999000001,
      explanation: '<b>Long queues</b> at the port.',
      provider: 'anthropic',
      modelVersion: 'rule-1',
      dataOrigin: 'SYNTHETIC',
    };
    show({ ...DETAIL, risk: RISK }, { explanation });
    expect(text()).toContain('<b>Long queues</b> at the port.');
    expect(text()).not.toContain('Port is congested');
    expect(text()).toContain('Written by AI');

    show({ ...DETAIL, risk: RISK }, { explanation: { ...explanation, provider: 'template' } });
    expect(text()).not.toContain('Written by AI');
  });

  it('shows the score, its reason and its own origin', () => {
    show({ ...DETAIL, risk: RISK, predictedEta: '2026-12-26T12:30:00Z' });
    const gauge = element().querySelector('[role=meter]')!;
    expect(gauge.getAttribute('aria-valuenow')).toBe('82');
    expect(gauge.querySelector('.value')!.getAttribute('style')).toContain('--risk-high');
    expect(text()).toContain('HIGH');
    expect(text()).toContain('SYNTHETIC');
    expect(text()).toContain('Port is congested');
    expect(text()).toMatch(/Predicted ETA\s*26 Dec, 12:30 UTC/);
  });

  it('shows what adds to the score, the largest part first, and who scored it', () => {
    show({ ...DETAIL, risk: RISK });
    open('Why');
    const parts = [...element().querySelectorAll('.parts li')];
    expect(parts.map((p) => p.textContent!.trim().replace(/\s+/g, ' '))).toEqual([
      'Port congestion25.0',
      'Speed drop7.5',
      'News0.0',
    ]);
    const widths = parts.map((p) => p.querySelector<HTMLElement>('.bar span')!.style.width);
    expect(widths).toEqual(['100%', '30%', '0%']);
    expect(text()).toContain('Scored by RULE, model rule-1');
    expect(text()).not.toContain('Unusual behaviour');
  });

  it('shows unusual behaviour and the fallback scorer', () => {
    const anomalyReasons = ['No AIS signal for 45 minutes', '<b>x</b>'];
    show({
      ...DETAIL,
      risk: { ...RISK, scorer: 'RULE_FALLBACK', anomalyFlag: true, anomalyReasons },
    });
    open('Why');
    expect(text()).toContain('Scored by RULE_FALLBACK, model rule-1');
    const items = [...element().querySelectorAll('.anomalies li')].map((li) => li.textContent);
    expect(items).toEqual(anomalyReasons);
  });

  it('compares the predicted with the reported arrival and says why', () => {
    const etaReasons = ['235 nm left to sail: 40.5 h shorter', '<b>x</b>'];
    const risk: RiskScore = { ...RISK, scorer: 'ML', etaReasons, etaModelOrigin: 'SYNTHETIC' };
    show({ ...DETAIL, risk, predictedEta: '2026-12-26T12:30:00Z' });
    expect(text()).toMatch(/Reported ETA\s*26 Dec, 06:30 UTC/);
    expect(text()).toMatch(/Predicted ETA\s*26 Dec, 12:30 UTC\s*Delay\s*6 h later than reported/);
    open('Why');
    const items = [...element().querySelectorAll('.reasons li')].map((li) => li.textContent);
    expect(items).toEqual(etaReasons);
    expect(text()).toContain(
      'Trained on synthetic voyages. Accuracy on real voyages has not been measured. Not for navigation.',
    );

    show({
      ...DETAIL,
      risk: { ...risk, etaModelOrigin: 'LIVE_DIGITRAFFIC' },
      predictedEta: '2026-12-26T12:30:00Z',
    });
    expect(text()).not.toContain('synthetic');
    expect(text()).toContain('Model trained on LIVE_DIGITRAFFIC data');
  });

  it('says when the arrival is only an estimate from distance and speed', () => {
    show({ ...DETAIL, risk: RISK, predictedEta: '2026-12-26T12:30:00Z' });
    open('Why');
    expect(text()).toContain('Remaining distance at the mean speed of the last 6 hours');
    expect(element().querySelector('.reasons')).toBeNull();
    show({ ...DETAIL, risk: RISK });
    expect(text()).not.toContain('Why this arrival');
  });

  it.each([
    [-3, '3 h earlier than reported'],
    [0.4, 'As reported'],
    [100, '4 days later than reported'],
  ])('puts a delay of %s hours into words', (delayHours, expected) => {
    show({ ...DETAIL, risk: { ...RISK, delayHours }, predictedEta: '2026-12-26T12:30:00Z' });
    expect(text()).toContain(expected);
  });

  it('says so when the distance is not known', () => {
    show({ ...DETAIL, remainingNm: null });
    open('Voyage');
    expect(text()).toMatch(/Distance left\s*Distance unknown/);
  });

  it('shows the simulated date beside the ETAs of a simulated vessel', () => {
    show({
      ...DETAIL,
      simulatedClock: { time: '2027-01-04T18:20:00Z', speedup: 10 },
      reportedEta: '2027-01-12T06:30:00Z',
      predictedEta: '2027-01-12T12:30:00Z',
    });
    expect(text()).toMatch(/Date now\s*4 Jan 2027, 18:20 UTC\s*Simulated clock, 10x speed/);
    expect(text()).toMatch(/Reported ETA\s*12 Jan 2027, 06:30 UTC/);
    expect(text()).toMatch(/Predicted ETA\s*12 Jan 2027, 12:30 UTC/);
  });

  it('prefers the live speed', () => {
    show(DETAIL, { live: { ...update(999000001, { sog: 17.25 }), name: null, lengthM: null } });
    open('Voyage');
    expect(text()).toMatch(/Speed\s*17\.3 kn/);
  });

  it('shows names as text, never as HTML', () => {
    show({ ...DETAIL, name: '<img src=x>' });
    expect(element().querySelector('img')).toBeNull();
    expect(text()).toContain('<img src=x>');
  });

  it('tells loading from failed, and can be closed', () => {
    show(undefined);
    expect(element().querySelector('app-loading')).not.toBeNull();
    show(undefined, { failed: true });
    expect(text()).toContain('Ship not available');

    const closed = vi.fn();
    fixture.componentInstance.closed.subscribe(closed);
    element().querySelector<HTMLButtonElement>('button.close')!.click();
    expect(closed).toHaveBeenCalledOnce();
    element().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(closed).toHaveBeenCalledTimes(2);
  });

  it('says what to do when there is no history or it cannot be loaded', async () => {
    const http = TestBed.inject(HttpTestingController);
    const url = '/api/v1/vessels/999000001/scores?hours=24';
    show(DETAIL);
    http.expectNone(url);
    open('History');
    expect(element().querySelector('app-loading')).not.toBeNull();
    http.expectOne(url).flush('', { status: 500, statusText: 'Server Error' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('It could not be loaded');
    });
    element().querySelector<HTMLButtonElement>('app-vessel-history button')!.click();
    fixture.detectChanges();
    http.expectOne(url).flush([]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('No scores yet');
    });
  });

  it('lists only the scores where the level changed, newest first', () => {
    const score = (ts: string, riskLevel: RiskScore['riskLevel']) => ({ ...RISK, ts, riskLevel });
    const scores = [score('1', 'LOW'), score('2', 'LOW'), score('3', 'HIGH'), score('4', 'LOW')];
    expect(levelChanges(scores).map((s) => s.ts)).toEqual(['4', '3', '1']);
  });
});
