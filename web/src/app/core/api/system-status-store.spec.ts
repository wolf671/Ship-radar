import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SystemStatusStore } from './system-status-store';

const URL = '/api/v1/system/status';

describe('SystemStatusStore', () => {
  let store: SystemStatusStore;
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [SystemStatusStore, provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(SystemStatusStore);
    http = TestBed.inject(HttpTestingController);
    vi.advanceTimersByTime(0);
  });

  afterEach(() => vi.useRealTimers());

  it('is checking until the first answer', () => {
    expect([store.backend(), store.ml()]).toEqual(['checking', 'checking']);
  });

  it('reports both services up', () => {
    http.expectOne(URL).flush({ mlAvailable: true });
    expect([store.backend(), store.ml()]).toEqual(['up', 'up']);
  });

  it('reports ml down while backend is up', () => {
    http.expectOne(URL).flush({ mlAvailable: false });
    expect([store.backend(), store.ml()]).toEqual(['up', 'down']);
  });

  it('reports backend down, then recovers on the next poll', () => {
    http.expectOne(URL).flush('', { status: 502, statusText: 'Bad Gateway' });
    expect([store.backend(), store.ml()]).toEqual(['down', 'unknown']);

    vi.advanceTimersByTime(5000);
    http.expectOne(URL).flush({ mlAvailable: true });
    expect([store.backend(), store.ml()]).toEqual(['up', 'up']);
  });
});
