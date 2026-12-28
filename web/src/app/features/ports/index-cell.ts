import { PercentPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { DataOrigin } from '../../core/api/models';
import { OriginBadge } from '../../shared/ui/origin-badge';

/** An index from 0 to 1 with the origin of its data. */
@Component({
  selector: 'app-index-cell',
  imports: [OriginBadge, PercentPipe],
  template: `
    @if (value() === null) {
      <span class="none">No data yet</span>
    } @else {
      {{ value() | percent }}
      @if (origin(); as origin) {
        <app-origin-badge [origin]="origin" />
      }
    }
  `,
  styles: `
    .none {
      color: var(--muted);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class IndexCell {
  readonly value = input.required<number | null>();
  readonly origin = input.required<DataOrigin | null>();
}
