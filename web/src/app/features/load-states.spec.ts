import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { expect, it } from 'vitest';
import { CoveragePage } from './coverage/coverage-page';
import { PortsPage } from './ports/ports-page';
import { RiskPage } from './risk/risk-page';
import { SignalsPage } from './signals/signals-page';
import { VesselsPage } from './vessels/vessels-page';

const PAGES: [string, Type<unknown>, string, object][] = [
  ['Coverage', CoveragePage, '/api/v1/coverage', []],
  [
    'Ships',
    VesselsPage,
    '/api/v1/vessels?limit=50&offset=0',
    { items: [], total: 0, limit: 50, offset: 0 },
  ],
  ['Ports', PortsPage, '/api/v1/ports', []],
  ['Scores', RiskPage, '/api/v1/risk/top?limit=20', []],
  [
    'Signals',
    SignalsPage,
    '/api/v1/signals?active=true&limit=1000',
    { items: [], total: 0, limit: 1000, offset: 0 },
  ],
];

it.each(PAGES)('%s: loading, failed, tried again, empty', async (what, page, url, nothing) => {
  TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
  });
  const fixture = TestBed.createComponent(page);
  const element = fixture.nativeElement as HTMLElement;
  const card = () => element.querySelector('.card')!;
  const request = () => {
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const wanted = http.expectOne(url);
    // The other tables of the page, and the status without an answer
    http
      .match(() => true)
      .forEach((other) => other.flush(other.request.url.endsWith('/system/status') ? null : []));
    return wanted;
  };
  const first = request();
  expect(card().querySelector('app-loading')).not.toBeNull();

  first.flush(null, { status: 503, statusText: 'x' });
  await fixture.whenStable();
  expect(card().textContent).toContain(`${what} could not be loaded`);

  card().querySelector('button')!.click();
  request().flush(nothing);
  await fixture.whenStable();
  expect(card().textContent).toMatch(/No /);
  expect(card().textContent).not.toContain('could not');
});
