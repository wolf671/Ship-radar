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
    expect(text()).toContain('Predicted ETA Not available yet');
    expect(text()).toContain('Not scored yet');
    expect(element().querySelector('app-risk-gauge')).toBeNull();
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
    show({ ...DETAIL, risk: { ...RISK, scorer: 'RULE_FALLBACK', anomalyFlag: true, anomalyReasons } });
    expect(text()).toContain('Scored by RULE_FALLBACK, model rule-1');
    const items = [...element().querySelectorAll('.anomalies li')].map((li) => li.textContent);
    expect(items).toEqual(anomalyReasons);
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
