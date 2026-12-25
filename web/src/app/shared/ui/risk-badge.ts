import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RiskLevel } from '../../core/api/models';
import { riskColor } from '../risk-colors';

@Component({
  selector: 'app-risk-badge',
  template: `{{ level() ?? 'UNKNOWN' }}`,
  host: {
    class: 'badge',
    '[style.background]': 'color()',
    // Black on yellow, white on the others: at least 4.5:1
    '[style.color]': "level() === 'MEDIUM' ? '#000' : '#fff'",
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RiskBadge {
  readonly level = input.required<RiskLevel | null>();
  protected readonly color = computed(() => riskColor(this.level()));
}
