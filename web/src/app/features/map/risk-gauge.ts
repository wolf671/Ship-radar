import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RiskLevel } from '../../core/api/models';
import { riskColor } from '../../shared/risk-colors';

/** Half circle from 0 to 100. */
@Component({
  selector: 'app-risk-gauge',
  template: `
    <svg
      viewBox="0 0 120 68"
      role="meter"
      aria-label="Risk score"
      aria-valuemin="0"
      aria-valuemax="100"
      [attr.aria-valuenow]="rounded()"
    >
      <path class="track" d="M10 60 A50 50 0 0 1 110 60" pathLength="100" />
      <path
        class="value"
        d="M10 60 A50 50 0 0 1 110 60"
        pathLength="100"
        [attr.stroke]="color()"
        [attr.stroke-dasharray]="score() + ' 100'"
      />
      <text x="60" y="58" text-anchor="middle">{{ rounded() }}</text>
    </svg>
  `,
  styles: `
    svg {
      display: block;
      margin: 0 auto;
      width: 160px;
    }
    path {
      fill: none;
      stroke-width: 12;
    }
    .track {
      stroke: var(--mat-sys-surface-variant);
    }
    text {
      fill: var(--mat-sys-on-surface);
      font-size: 26px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RiskGauge {
  readonly score = input.required<number>();
  readonly level = input.required<RiskLevel>();
  protected readonly rounded = computed(() => Math.round(this.score()));
  protected readonly color = computed(() => riskColor(this.level()));
}
