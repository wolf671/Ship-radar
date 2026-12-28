import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { NgxEchartsDirective, provideEchartsCore } from 'ngx-echarts';
import { ApiClient } from '../../core/api/api-client';
import { DataOrigin, RiskScore } from '../../core/api/models';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';

const MAX_CHANGES = 8;

/** The scores at which the level became another one, newest first. The oldest score counts as one. */
export function levelChanges(scores: RiskScore[]): RiskScore[] {
  return scores
    .filter((score, i) => score.riskLevel !== scores[i - 1]?.riskLevel)
    .reverse()
    .slice(0, MAX_CHANGES);
}

/** The scores of the last 24 hours. */
@Component({
  selector: 'app-vessel-history',
  imports: [DatePipe, EmptyState, Loading, NgxEchartsDirective, OriginBadge, RiskBadge],
  template: `
    @if (scores(); as scores) {
      @if (scores.length) {
        <h3>
          Risk score, last 24 hours
          @for (origin of origins(); track origin) {
            <app-origin-badge [origin]="origin" />
          }
        </h3>
        <div
          echarts
          class="chart"
          role="img"
          aria-label="Risk score of the last 24 hours. The list below has the changes."
          [options]="chart()"
          [initOpts]="{ renderer: 'svg' }"
        ></div>
        <h3 id="changes">Changes of the level</h3>
        <ol aria-labelledby="changes">
          @for (score of changes(); track score.ts) {
            <li>
              <span class="numbers">{{ score.ts | date: 'd MMM, HH:mm' : 'UTC' }} UTC</span>
              <app-risk-badge [level]="score.riskLevel" />
              <span class="reason">{{ score.topReason }}</span>
            </li>
          }
        </ol>
        <p class="note">Times are real, also for ships with a simulated clock.</p>
      } @else {
        <app-empty-state title="No scores yet">
          New ships get a score in a minute. Open this tab again then.
        </app-empty-state>
      }
    } @else if (resource.error()) {
      <app-empty-state title="No history" icon="pi pi-exclamation-triangle">
        <p>It could not be loaded.</p>
        <button type="button" class="button" (click)="resource.reload()">Try again</button>
      </app-empty-state>
    } @else {
      <app-loading />
    }
  `,
  styles: `
    h3 {
      align-items: center;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .chart {
      height: 180px;
    }
    ol {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      align-items: center;
      border-bottom: 1px solid var(--border);
      display: flex;
      flex-wrap: wrap;
      gap: 4px 8px;
      padding: 8px 0;
    }
    .numbers {
      color: var(--muted);
    }
    .reason {
      flex: 1 0 100%;
    }
  `,
  providers: [
    provideEchartsCore({ echarts: () => import('../../shared/echarts').then((m) => m.default) }),
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselHistory {
  readonly mmsi = input.required<number>();
  protected readonly resource = inject(ApiClient).scores(this.mmsi);

  // value() throws after a failed request
  protected readonly scores = computed(() =>
    this.resource.hasValue() ? this.resource.value() : undefined,
  );
  protected readonly changes = computed(() => levelChanges(this.scores() ?? []));
  protected readonly origins = computed(() => [
    ...new Set<DataOrigin>((this.scores() ?? []).map((s) => s.dataOrigin)),
  ]);
  protected readonly chart = computed(() => ({
    animation: false,
    useUTC: true,
    textStyle: { fontFamily: 'Inter Variable, sans-serif' },
    tooltip: {
      trigger: 'axis',
      confine: true,
      backgroundColor: 'var(--raised)',
      borderColor: 'var(--border)',
      textStyle: { color: 'var(--text)' },
      valueFormatter: (value: number) => value.toFixed(1),
    },
    grid: { top: 12, left: 0, right: 12, bottom: 0, containLabel: true },
    xAxis: {
      type: 'time',
      axisLabel: { color: 'var(--muted)', formatter: '{HH}:{mm}', hideOverlap: true },
      axisLine: { lineStyle: { color: 'var(--border)' } },
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 100,
      axisLabel: { color: 'var(--muted)' },
      splitLine: { lineStyle: { color: 'var(--border)' } },
    },
    series: [
      {
        name: 'Risk score',
        type: 'line',
        showSymbol: (this.scores()?.length ?? 0) < 2,
        lineStyle: { width: 2, color: 'var(--accent)' },
        itemStyle: { color: 'var(--accent)' },
        data: (this.scores() ?? []).map((s) => [s.ts, s.riskScore]),
      },
    ],
  }));
}
