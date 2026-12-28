import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RiskLevel } from '../../core/api/models';
import { riskColor, riskIcon } from '../risk-colors';

@Component({
  selector: 'app-risk-badge',
  template: `<span [class]="icon()" aria-hidden="true"></span>{{ level() ?? 'UNKNOWN' }}`,
  host: { class: 'badge', '[style.background]': 'color()' },
  styles: `
    :host {
      color: var(--on-risk);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RiskBadge {
  readonly level = input.required<RiskLevel | null>();
  protected readonly color = computed(() => riskColor(this.level()));
  protected readonly icon = computed(() => riskIcon(this.level()));
}
