import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './app';
import { routes } from './app.routes';
import { DataOrigin } from './core/api/models';
import { MapView } from './features/map/map-view';
import { INDIA } from './features/map/regions';
import { ORIGIN_LABELS } from './shared/ui/origin-badge';
import { FakeEventSource, summary } from './testing/fakes';

describe('App', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  const start = async (url: string, origin: DataOrigin) => {
    fixture = TestBed.createComponent(App);
    http = TestBed.inject(HttpTestingController);
    await TestBed.inject(Router).navigateByUrl(url);
    FakeEventSource.latest.open();
    await vi.waitFor(() =>
      http
        .expectOne('/api/v1/system/status')
        .flush({ mlAvailable: true, dbAvailable: true, demoMode: 'offline', providers: [] }),
    );
    await vi.waitFor(() =>
      http
        .expectOne('/api/v1/vessels?limit=2000')
        .flush({ items: [summary(1, { dataOrigin: origin })], total: 1, limit: 2000, offset: 0 }),
    );
    // The status timer never ends, so whenStable would wait forever
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('Backend: up');
    });
  };

  beforeEach(() => {
    vi.stubGlobal('EventSource', FakeEventSource);
    FakeEventSource.instances = [];
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes, withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
  });

  afterEach(() => vi.unstubAllGlobals());

  it('shows the state of the services, and the banner for simulated vessels', async () => {
    await start('/dashboard', 'SIMULATED');
    expect(text()).toContain('ML: up');
    expect(text()).toContain('Stream: up');
    expect(text()).toContain('ML service: up');
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('DEMO MODE');
    });
  });

  it('has no banner for live vessels', async () => {
    await start('/vessels', 'LIVE_DIGITRAFFIC');
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('SHIP 1');
    });
    expect(text()).not.toContain('DEMO MODE');
  });

  it('says once that a vessel turned HIGH, with its origin', async () => {
    await start('/vessels', 'SIMULATED');
    FakeEventSource.latest.send('alert', {
      id: 7,
      mmsi: 1,
      ts: '2026-12-26T10:00:00Z',
      riskLevel: 'HIGH',
      message: 'Storm near the vessel',
      dataOrigin: 'SIMULATED',
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('High risk: SHIP 1 Storm near the vessel SIMULATED');
    });
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.alert a')!.getAttribute('href')).toBe('/?mmsi=1');
    page.querySelector<HTMLButtonElement>('.alert button')!.click();
    fixture.detectChanges();
    expect(text()).not.toContain('High risk:');
  });

  it('starts the offline demo where its story happens, and follows a link to another vessel', async () => {
    await start('/', 'REPLAY');
    const map = fixture.debugElement.query(By.directive(MapView)).componentInstance as MapView;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(map.viewport()).toEqual({ bounds: INDIA.bounds });
    });
    await TestBed.inject(Router).navigateByUrl('/?mmsi=1');
    fixture.detectChanges();
    expect(map.viewport()).toEqual({ center: [65, 5], zoom: 7 });

    // A click on the map does not move it
    map.vesselClick.emit(2);
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/?mmsi=2'));
    fixture.detectChanges();
    expect(map.viewport()).toEqual({ center: [65, 5], zoom: 7 });
  });

  it('explains every origin on the About page', async () => {
    await start('/about', 'SIMULATED');
    await vi.waitFor(() => {
      fixture.detectChanges();
      for (const origin of Object.keys(ORIGIN_LABELS)) expect(text()).toContain(origin);
    });
    expect(text()).toContain('Not for navigation');
  });

  it('opens the vessel from the address, and explains a browser without WebGL', async () => {
    await start('/?mmsi=1', 'LIVE_DIGITRAFFIC');
    http.expectOne('/api/v1/vessels/1').flush({ ...summary(1), destination: 'KOTKA' });
    http.expectOne('/api/v1/vessels/1/track?hours=6').flush({
      type: 'Feature',
      geometry: null,
      properties: { mmsi: 1, times: [], speeds: [], dataOrigin: null },
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('KOTKA');
      expect(text()).toContain('1 of 1 vessels');
      expect(text()).toContain('The map cannot be shown');
      expect(text()).toContain('Fintraffic / digitraffic.fi');
    });
  });
});
