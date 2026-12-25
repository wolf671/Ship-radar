import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { errorInterceptor, SILENT } from './error-interceptor';

describe('errorInterceptor', () => {
  const open = vi.fn();
  let http: HttpClient;
  let server: HttpTestingController;

  beforeEach(() => {
    open.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([errorInterceptor])),
        provideHttpClientTesting(),
        { provide: MatSnackBar, useValue: { open } },
      ],
    });
    http = TestBed.inject(HttpClient);
    server = TestBed.inject(HttpTestingController);
  });

  it.each([
    [{ detail: 'Unknown vessel 5' }, 404, 'Unknown vessel 5'],
    ['<html>', 502, 'Request failed (502)'],
  ])('shows what went wrong', (body, status, message) => {
    http.get('/x').subscribe({ error: () => undefined });
    server.expectOne('/x').flush(body, { status, statusText: 'Error' });
    expect(open).toHaveBeenCalledWith(message, 'Close', expect.anything());
  });

  it('says when the server cannot be reached', () => {
    http.get('/x').subscribe({ error: () => undefined });
    server.expectOne('/x').error(new ProgressEvent('error'));
    expect(open).toHaveBeenCalledWith('The server cannot be reached', 'Close', expect.anything());
  });

  it('stays quiet for silent requests', () => {
    const context = new HttpContext().set(SILENT, true);
    http.get('/x', { context }).subscribe({ error: () => undefined });
    server.expectOne('/x').flush('', { status: 502, statusText: 'Error' });
    expect(open).not.toHaveBeenCalled();
  });
});
