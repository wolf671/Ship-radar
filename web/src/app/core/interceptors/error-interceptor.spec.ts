import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from '@openng/optimus-ui/api';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { errorInterceptor, SILENT } from './error-interceptor';

describe('errorInterceptor', () => {
  const add = vi.fn();
  let http: HttpClient;
  let server: HttpTestingController;

  beforeEach(() => {
    add.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([errorInterceptor])),
        provideHttpClientTesting(),
        { provide: MessageService, useValue: { add } },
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
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ summary: message }));
  });

  it('says when the server cannot be reached', () => {
    http.get('/x').subscribe({ error: () => undefined });
    server.expectOne('/x').error(new ProgressEvent('error'));
    expect(add).toHaveBeenCalledWith(
      expect.objectContaining({ summary: 'The server cannot be reached' }),
    );
  });

  it('stays quiet for silent requests', () => {
    const context = new HttpContext().set(SILENT, true);
    http.get('/x', { context }).subscribe({ error: () => undefined });
    server.expectOne('/x').flush('', { status: 502, statusText: 'Error' });
    expect(add).not.toHaveBeenCalled();
  });
});
