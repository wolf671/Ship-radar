import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap, timer } from 'rxjs';
import { SystemStatus } from './models';

export type ServiceState = 'checking' | 'up' | 'down' | 'unknown';

const POLL_MS = 5000;

/** Polls backend for as long as the component that provides it is alive. */
@Injectable()
export class SystemStatusStore {
  private readonly http = inject(HttpClient);

  /** undefined before the first answer, null when backend cannot be reached. */
  private readonly status = toSignal(
    timer(0, POLL_MS).pipe(
      switchMap(() =>
        this.http.get<SystemStatus>('/api/v1/system/status').pipe(catchError(() => of(null))),
      ),
    ),
  );

  readonly backend = computed<ServiceState>(() => {
    const status = this.status();
    return status === undefined ? 'checking' : status ? 'up' : 'down';
  });

  /** ml is only visible through backend, so its state is unknown while backend is down. */
  readonly ml = computed<ServiceState>(() => {
    const status = this.status();
    if (status === undefined) return 'checking';
    if (status === null) return 'unknown';
    return status.mlAvailable ? 'up' : 'down';
  });
}
