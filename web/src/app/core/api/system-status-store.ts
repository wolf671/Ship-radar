import { HttpClient, HttpContext } from '@angular/common/http';
import { computed, inject, Injectable } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap, timer } from 'rxjs';
import { SILENT } from '../interceptors/error-interceptor';
import { SystemStatus } from './models';

export type ServiceState = 'checking' | 'up' | 'down' | 'unknown';

const POLL_MS = 5000;

@Injectable({ providedIn: 'root' })
export class SystemStatusStore {
  private readonly http = inject(HttpClient);

  /** undefined before the first answer, null when backend cannot be reached. */
  readonly status = toSignal(
    timer(0, POLL_MS).pipe(
      switchMap(() =>
        this.http
          .get<SystemStatus>('/api/v1/system/status', { context: new HttpContext().set(SILENT, true) })
          .pipe(catchError(() => of(null))),
      ),
    ),
  );

  readonly backend = computed<ServiceState>(() => {
    const status = this.status();
    return status === undefined ? 'checking' : status ? 'up' : 'down';
  });

  readonly database = computed(() => this.behindBackend('dbAvailable'));
  readonly ml = computed(() => this.behindBackend('mlAvailable'));

  /** These are only visible through backend, so their state is unknown while backend is down. */
  private behindBackend(service: 'dbAvailable' | 'mlAvailable'): ServiceState {
    const status = this.status();
    if (status === undefined) return 'checking';
    if (status === null) return 'unknown';
    return status[service] ? 'up' : 'down';
  }
}
