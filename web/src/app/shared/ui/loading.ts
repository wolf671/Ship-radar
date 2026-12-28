import { ChangeDetectionStrategy, Component } from '@angular/core';
import { Skeleton } from '@openng/optimus-ui/skeleton';

/** Grey lines where the content will be. */
@Component({
  selector: 'app-loading',
  imports: [Skeleton],
  template: `
    <p-skeleton width="60%" height="20px" />
    <p-skeleton height="14px" />
    <p-skeleton height="14px" />
    <p-skeleton width="80%" height="14px" />
  `,
  host: { role: 'status', 'aria-label': 'Loading' },
  styles: `
    :host {
      display: grid;
      gap: 12px;
      padding: 8px 0;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Loading {}
