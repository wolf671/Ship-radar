import { DestroyRef, inject } from '@angular/core';

/** Repeats while the component exists. Call it in an injection context. */
export function everyMinute(work: () => void): void {
  const timer = setInterval(work, 60_000);
  inject(DestroyRef).onDestroy(() => clearInterval(timer));
}
