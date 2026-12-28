import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { MessageService } from '@openng/optimus-ui/api';
import { tap } from 'rxjs';

/** Set on requests whose failure is shown elsewhere. */
export const SILENT = new HttpContextToken(() => false);

export function errorMessage(error: HttpErrorResponse): string {
  if (error.status === 0) return 'The server cannot be reached';
  // Problem details (RFC 9457)
  const detail: unknown = error.error?.detail;
  return typeof detail === 'string' ? detail : `Request failed (${error.status})`;
}

export const errorInterceptor: HttpInterceptorFn = (request, next) => {
  const messages = inject(MessageService);
  return next(request).pipe(
    tap({
      error: (error: unknown) => {
        if (error instanceof HttpErrorResponse && !request.context.get(SILENT)) {
          messages.add({ severity: 'secondary', summary: errorMessage(error), life: 6000 });
        }
      },
    }),
  );
};
