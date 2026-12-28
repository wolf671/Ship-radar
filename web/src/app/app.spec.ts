import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { MessageService } from '@openng/optimus-ui/api';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './app';
import { routes } from './app.routes';
import { DataOrigin } from './core/api/models';
import { MapView } from './features/map/map-view';
import { INDIA } from './features/map/regions';
import { ORIGIN_LABELS } from './shared/ui/origin-badge';
import { FakeEventSource, mapVessel, stubBrowser, summary } from './testing/fakes';

describe('App', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;
  const button = (label: string) =>
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
      `button[aria-label^="${label}"]`,
    );
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  const ships = (dataOrigin: DataOrigin) => ({
    items: [summary(1, { dataOrigin })],
    total: 1,
    limit: 50,
    offset: 0,
  });

  const start = async (url: string, origin: DataOrigin) => {
    fixture = TestBed.createComponent(App);
    http = TestBed.inject(HttpTestingController);
    await TestBed.inject(Router).navigateByUrl(url);
    FakeEventSource.latest.open();
    await vi.waitFor(() =>
      http.expectOne('/api/v1/system/status').flush({
        mlAvailable: true,
        dbAvailable: true,
        demoMode: 'offline',
        providers: origin === 'SIMULATED' ? [{ name: 'simulator', healthy: true }] : [],
        dataSources: [],
      }),
    );
    // The status timer never ends, so whenStable would wait forever
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(button('Health: all good')).not.toBeNull();
    });
  };

  beforeEach(() => {
    stubBrowser();
    FakeEventSource.instances = [];
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes, withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
        MessageService,
      ],
    });
  });

  afterEach(() => vi.unstubAllGlobals());

  it('shows the state of the services, and the label for simulated ships on every page', async () => {
    await start('/dashboard', 'SIMULATED');
    button('Health')!.click();
    fixture.detectChanges();
    await vi.waitFor(() => {
      const panel = document.querySelector('[role=dialog]')!.textContent;
      for (const name of ['Backend', 'ML service', 'Database', 'Live stream']) {
        expect(panel).toContain(`${name}: up`);
      }
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('DEMO: some ships are simulated');
    });
  });

  it('has no label for live vessels', async () => {
    await start('/vessels', 'LIVE_DIGITRAFFIC');
    http.expectOne('/api/v1/vessels?limit=50&offset=0').flush(ships('LIVE_DIGITRAFFIC'));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('SHIP 1');
    });
    expect(text()).not.toContain('DEMO: some ships are simulated');
  });

  it('says once that a vessel turned HIGH, with its origin', async () => {
    await start('/vessels', 'SIMULATED');
    http.expectOne('/api/v1/vessels?riskLevel=HIGH&limit=200').flush(ships('SIMULATED'));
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
      expect(text()).toMatch(
        /High risk: SHIP 1\s*Storm near the vessel\s*Show on the map\s*SIMULATED/,
      );
    });
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.message a')!.getAttribute('href')).toBe('/?mmsi=1');
    expect(page.querySelectorAll('.message')).toHaveLength(1);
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
    // Not before the position is known
    expect(map.viewport()).toEqual({ bounds: INDIA.bounds });
    http.expectOne('/api/v1/vessels/1').flush(summary(1));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(map.viewport()).toEqual({ center: [65, 5], zoom: 7 });
    });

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
    // Without a map there is no visible area, so the whole world
    http
      .expectOne('/api/v1/vessels/map?bbox=-180,-90,180,90')
      .flush([mapVessel(1, { dataOrigin: 'LIVE_DIGITRAFFIC' })]);
    http.expectOne('/api/v1/vessels/1').flush({ ...summary(1), destination: 'KOTKA' });
    http.expectOne('/api/v1/vessels/1/track?hours=6').flush({
      type: 'Feature',
      geometry: null,
      properties: { mmsi: 1, times: [], speeds: [], dataOrigin: null },
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(text()).toContain('MMSI 1');
      expect(text()).toContain('Not scored yet');
      expect(text()).toContain('1 of 1 ships');
      expect(text()).toContain('The map cannot be shown');
      expect(text()).toContain('Fintraffic / digitraffic.fi');
    });
  });

  it('opens the search with Ctrl+K and marks the current page', async () => {
    await start('/ports', 'REPLAY');
    const current = (fixture.nativeElement as HTMLElement).querySelectorAll('[aria-current=page]');
    expect([...current].map((e) => e.textContent!.trim())).toEqual(['Ports']);

    const event = new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, cancelable: true });
    document.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(document.querySelector('[role=combobox]')).not.toBeNull();
    });
  });
});
