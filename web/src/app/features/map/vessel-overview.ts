import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Explanation, VesselDetail } from '../../core/api/models';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';
import { RiskGauge } from './risk-gauge';
import { VesselEtas } from './vessel-etas';

@Component({
  selector: 'app-vessel-overview',
  imports: [OriginBadge, RiskBadge, RiskGauge, VesselEtas],
  template: `
    @if (vessel().risk; as risk) {
      <div class="score">
        <app-risk-gauge [score]="risk.riskScore" [level]="risk.riskLevel" />
        <p>
          <app-risk-badge [level]="risk.riskLevel" />
          <app-origin-badge [origin]="risk.dataOrigin" />
        </p>
      </div>
      <p class="reason">{{ explanation()?.explanation ?? risk.topReason }}</p>
      @if (explanation()?.provider === 'anthropic') {
        <p class="note ai">Written by AI from the points under "Why". It can be wrong.</p>
      }
    } @else {
      <p><app-risk-badge [level]="null" /> Not scored yet. New ships get a score in a minute.</p>
    }
    <app-vessel-etas [vessel]="vessel()" />
  `,
  styles: `
    .score {
      align-items: center;
      display: flex;
      gap: 16px;
    }
    .score p {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 0;
    }
    .reason {
      font: var(--font-strong);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselOverview {
  readonly vessel = input.required<VesselDetail>();
  /** Shown in place of the main reason */
  readonly explanation = input<Explanation>();
}
