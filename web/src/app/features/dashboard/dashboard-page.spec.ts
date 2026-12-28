import { ViewportScroller } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, MockInstance, vi } from 'vitest';
import { CongestionDay, DelayGroup, EtaAccuracy, LateShip, PortRisk } from '../../core/api/models';
import { delayChart, originText, portsChart, trendChart } from './charts';
import { DashboardPage } from './dashboard-page';
import echarts from '../../shared/echarts';
import { EtaAccuracyCard } from './eta-accuracy-card';

const port = (locode: string, name: string, changes: Partial<PortRisk> = {}): PortRisk => ({
  locode,
  name,
  country: locode.slice(0, 2),
  shipsTotal: 2,
  shipsHigh: 1,
  shipsMedium: 0,
  avgDelayHours: 3,
  waitingNow: null,
  originMix: { SIMULATED: 2 },
  dataOrigin: 'SIMULATED',
  etaModelOrigin: 'SYNTHETIC',
  ...changes,
});
const LATE: LateShip = {
  mmsi: 999000005,
  name: '<b>SIM NORDIC LIGHT</b>',
  reportedEta: '2026-12-26T08:00:00Z',
  predictedEta: '2026-12-26T21:30:00Z',
  delayHours: 13.5,
  riskScore: 72,
  riskLevel: 'HIGH',
  dataOrigin: 'SIMULATED',
  etaModelOrigin: 'SYNTHETIC',
};
const GROUP: DelayGroup = {
  kind: 'ROUTE',
  name: 'Mundra to Jebel Ali',
  n: 3,
  avgDelayHours: 1.5,
  p90DelayHours: 4,
  originMix: { SIMULATED: 3 },
  dataOrigin: 'SIMULATED',
  etaModelOrigin: null,
};
const DAY: CongestionDay = {
  day: '2026-12-25',
  vesselsWaiting: 4,
  medianWaitHours: null,
  portwatchCalls: null,
  source: 'ais',
  dataOrigin: 'SIMULATED',
};

const ACCURACY: EtaAccuracy = {
  hoursBefore: 24,
  arrivals: 5,
  modelErrorHours: 7.6,
  modelBiasHours: 7.5,
  reportedErrorHours: 0,
  modelCloser: 0,
  originMix: { SIMULATED: 5 },
  dataOrigin: 'SIMULATED',
  etaModelOrigin: 'SYNTHETIC',
};

describe('DashboardPage', () => {
  let scrollTo: MockInstance;
  let fixture: ComponentFixture<DashboardPage>;
  let http: HttpTestingController;
  const element = () => fixture.nativeElement as HTMLElement;
  const text = () => element().textContent!.replace(/\s+/g, ' ');
  const answer = (path: string, body: object) =>
    http.expectOne((r) => r.urlWithParams === `/api/v1/${path}`).flush(body);
  const chart = () => {
    const node = element().querySelector<HTMLElement>('[role=img]')!;
    return echarts.getInstanceByDom(node) as unknown as {
      trigger(type: string, event: object): void;
    };
  };

  beforeEach(async () => {
    // jsdom has none, and the charts watch their size with it
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe = () => undefined;
        unobserve = () => undefined;
        disconnect = () => undefined;
      },
    );
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { fragment: 'accuracy' } } },
      ],
    });
    scrollTo = vi.spyOn(TestBed.inject(ViewportScroller), 'scrollToAnchor').mockReturnValue();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DashboardPage);
    fixture.detectChanges();
    answer('reports/summary', {
      shipsTracked: 12,
      shipsHigh: 1,
      shipsWithoutPort: 5,
      shipsWithDelay: 4,
      avgDelayHours: 2.4,
      originMix: { SIMULATED: 12 },
      etaModelOrigin: 'SYNTHETIC',
    });
    answer('reports/ports-at-risk', [
      port('LKCMB', 'Colombo'),
      port('INMUN', 'Mundra', { shipsHigh: 0 }),
      port('FIHEL', 'Helsinki', { shipsTotal: 0, shipsHigh: 0, originMix: {} }),
    ]);
    answer('reports/delay-by-route', [GROUP]);
    answer('reports/eta-accuracy', [ACCURACY]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      answer('reports/late-ships?locode=LKCMB', [LATE]);
    });
    answer('reports/congestion-trend?locode=LKCMB', []);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(chart()).toBeTruthy();
      expect(text()).toContain('SIM NORDIC LIGHT');
    });
  });

  afterEach(() => {
    fixture.destroy();
    vi.unstubAllGlobals();
  });

  it('goes to the linked section once, when the charts above it are there', async () => {
    await vi.waitFor(() => expect(scrollTo).toHaveBeenCalledExactlyOnceWith('accuracy'));
  });

  it('shows the figures with their origin and the limits of the model', () => {
    expect(text()).toMatch(/Ships tracked ?12 ?SIMULATED/);
    expect(text()).toMatch(/High risk ?1/);
    expect(text()).toMatch(/2.4 h ?Over 4 ships. The arrival model is trained on SYNTHETIC data/);
    expect(text()).toContain('5 more ships have no known destination port');
    expect(text()).toContain('Data: Sri Lanka: SIMULATED · India: SIMULATED');
  });

  it('never presents simulated arrivals as the accuracy for real ships', () => {
    expect(text()).toMatch(/Real ships ?No arrival to compare in the last 7 days/);
    expect(text()).toMatch(/Simulated or recorded ships ?This shows that the check works, not how/);
    expect(text()).toMatch(/24 h before ?5 ?7.6 h ?0 h ?0 of 5 ?7.5 h too late/);
  });

  it('leads from the port with the highest risk to its late ships and on to the vessel panel', () => {
    expect(text()).toContain('Late ships to Colombo');
    const link = element().querySelector<HTMLAnchorElement>('.late a')!;
    expect(link.getAttribute('href')).toBe('/?mmsi=999000005');
    // A name from a ship is text, never markup
    expect(link.textContent).toBe('<b>SIM NORDIC LIGHT</b>');
    expect(text()).toContain('26 Dec, 21:30 UTC');
    expect(text()).toContain('Times of simulated ships are on their simulated clock.');
  });

  it('shows the late ships and the trend of the port that was clicked', async () => {
    chart().trigger('click', { name: 'Mundra' });
    fixture.detectChanges();
    answer('reports/late-ships?locode=INMUN', []);
    answer('reports/congestion-trend?locode=INMUN', [DAY]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('No ship is predicted to arrive late');
    });
    expect(text()).toContain('Late ships to Mundra');
    expect(text()).toMatch(/Ships waiting at Mundra ?Data: SIMULATED/);

    // The name on the axis works too, and something without a name does nothing
    chart().trigger('click', { value: 'Colombo' });
    chart().trigger('click', { value: 3 });
    fixture.detectChanges();
    expect(text()).toContain('Late ships to Colombo');
  });
});

describe('EtaAccuracyCard', () => {
  const shown = (arrivals: number) => {
    const fixture = TestBed.createComponent(EtaAccuracyCard);
    fixture.componentRef.setInput('accuracy', [
      { ...ACCURACY, arrivals, modelBiasHours: -1.5, dataOrigin: 'LIVE_DIGITRAFFIC' },
    ]);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent;
  };

  it('judges real ships only with enough arrivals', () => {
    expect(shown(29)).toContain('Too early to judge');
    expect(shown(30)).not.toContain('Too early to judge');
    expect(shown(30)).toContain('1.5 h too early');
    expect(shown(30)).not.toContain('Simulated');
  });
});

describe('charts', () => {
  it('names origins, with numbers only for a mix', () => {
    expect(originText({})).toBe('');
    expect(originText({ LIVE_DIGITRAFFIC: 2, LIVE_OTHER: 1 })).toBe('LIVE');
    expect(originText({ SIMULATED: 1, LIVE_DIGITRAFFIC: 20 })).toBe('LIVE 20, SIMULATED 1');
  });

  it('adds up the origins of the ports of a country and leaves out empty ports', () => {
    const data = portsChart([
      port('INMUN', 'Mundra'),
      port('INNSA', 'Nhava Sheva', { originMix: { LIVE_DIGITRAFFIC: 1, SIMULATED: 1 } }),
      port('FIHEL', 'Helsinki', { shipsTotal: 0 }),
    ]);
    expect(data.origins).toBe('India: SIMULATED 3, LIVE 1');
    expect(data.rows.map((r) => r[0])).toEqual(['Mundra', 'Nhava Sheva']);
  });

  it('keeps routes and chokepoints apart and says when bars are missing', () => {
    const routes = Array.from({ length: 13 }, (_, i) => ({ ...GROUP, name: `Route ${i}` }));
    const data = delayChart([...routes, { ...GROUP, kind: 'CHOKEPOINT', name: 'Suez' }], 'ROUTE');
    expect(data.rows).toHaveLength(13);
    expect(data.origins).toBe('SIMULATED · the 12 longest of 13');
    expect(delayChart([GROUP], 'CHOKEPOINT').rows).toEqual([]);
  });

  it('draws only the days with a value', () => {
    const calls = {
      ...DAY,
      vesselsWaiting: null,
      portwatchCalls: 9,
      dataOrigin: 'LIVE_OTHER' as const,
    };
    expect(trendChart([DAY, calls], 'portwatchCalls', 'Port calls').rows).toEqual([
      ['2026-12-25', 9, 'LIVE'],
    ]);
  });
});
