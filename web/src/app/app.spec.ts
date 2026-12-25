import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { describe, expect, it, vi } from 'vitest';
import { routes } from './app.routes';

describe('home page', () => {
  it('shows both services as up', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
    const harness = await RouterTestingHarness.create('/');
    const http = TestBed.inject(HttpTestingController);

    await vi.waitFor(() => http.expectOne('/api/v1/system/status').flush({ mlAvailable: true }));
    harness.detectChanges();

    const text = harness.routeNativeElement?.textContent;
    expect(text).toMatch(/Backend:\s*up/);
    expect(text).toMatch(/ML service:\s*up/);
  });
});
