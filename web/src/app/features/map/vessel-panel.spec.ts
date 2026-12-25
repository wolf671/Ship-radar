import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { RiskScore, VesselDetail } from '../../core/api/models';
import { summary, update } from '../../testing/fakes';
import { VesselPanel } from './vessel-panel';

const DETAIL: VesselDetail = {
  ...summary(999000001, { name: 'DEMO TRADER' }),
  imo: null,
  callSign: null,
  widthM: 32,
  draughtM: 11,
  destination: 'NHAVA SHEVA',
  destLocode: 'INNSA',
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

describe('VesselPanel', () => {
  let fixture: ComponentFixture<VesselPanel>;
  const element = () => fixture.nativeElement as HTMLElement;
  const text = () => element().textContent!.replace(/\s+/g, ' ');
  const show = (vessel: VesselDetail | undefined, inputs: Record<string, unknown> = {}) => {
    fixture.componentRef.setInput('vessel', vessel);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    fixture.detectChanges();
  };

  beforeEach(() => {
    fixture = TestBed.createComponent(VesselPanel);
  });

  it('shows the vessel before it has a score', () => {
    show(DETAIL);
    expect(text()).toContain('DEMO TRADER');
    expect(text()).toContain('MMSI 999000001');
    expect(text()).toContain('SIMULATED');
    expect(text()).toContain('NHAVA SHEVA (INNSA)');
    expect(text()).toMatch(/Reported ETA\s*26 Dec, 06:30 UTC/);
    expect(text()).toContain('Predicted ETA Not available');
    expect(text()).toContain('Not scored yet');
    expect(element().querySelector('app-risk-gauge')).toBeNull();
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
    expect(gauge.querySelector('.value')!.getAttribute('stroke')).toBe('#c62828');
    expect(text()).toContain('HIGH');
    expect(text()).toContain('SYNTHETIC');
    expect(text()).toContain('Port is congested');
    expect(text()).toMatch(/Predicted ETA\s*26 Dec, 12:30 UTC/);
  });

  it('shows what adds to the score, the largest part first, and who scored it', () => {
    show({ ...DETAIL, risk: RISK });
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
    expect(text()).toContain('Scored by RULE_FALLBACK, model rule-1');
    const items = [...element().querySelectorAll('.anomalies li')].map((li) => li.textContent);
    expect(items).toEqual(anomalyReasons);
  });

  it('compares the predicted with the reported arrival and says why', () => {
    const etaReasons = ['235 nm left to sail: 40.5 h shorter', '<b>x</b>'];
    const risk: RiskScore = { ...RISK, scorer: 'ML', etaReasons, etaModelOrigin: 'SYNTHETIC' };
    show({ ...DETAIL, risk, predictedEta: '2026-12-26T12:30:00Z' });
    expect(text()).toMatch(/Reported ETA\s*26 Dec, 06:30 UTC/);
    expect(text()).toMatch(/Predicted ETA\s*26 Dec, 12:30 UTC \(6 h later than reported\)/);
    const items = [...element().querySelectorAll('.reasons li')].map((li) => li.textContent);
    expect(items).toEqual(etaReasons);
    expect(text()).toContain('Model trained on synthetic data');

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
    expect(text()).toContain('Remaining distance at the mean speed of the last 6 hours');
    expect(element().querySelector('.reasons')).toBeNull();
    show({ ...DETAIL, risk: RISK });
    expect(text()).not.toContain('Why this prediction');
  });

  it.each([
    [-3, '(3 h earlier than reported)'],
    [0.4, '(as reported)'],
    [100, '(4 days later than reported)'],
  ])('puts a delay of %s hours into words', (delayHours, expected) => {
    show({ ...DETAIL, risk: { ...RISK, delayHours }, predictedEta: '2026-12-26T12:30:00Z' });
    expect(text()).toContain(expected);
  });

  it('prefers the live speed', () => {
    show(DETAIL, { live: { ...update(999000001, { sog: 17.25 }), name: null, lengthM: null } });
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
    expect(text()).toContain('Vessel not available');

    const closed = vi.fn();
    fixture.componentInstance.closed.subscribe(closed);
    element().querySelector<HTMLButtonElement>('button.close')!.click();
    expect(closed).toHaveBeenCalledOnce();
  });
});
