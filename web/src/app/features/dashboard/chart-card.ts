import { HttpResourceRef } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ECElementEvent, EChartsCoreOption } from 'echarts/core';
import { NgxEchartsDirective, provideEchartsCore } from 'ngx-echarts';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';

/** What the chart shows: also the table for those who cannot see or point at it. */
export interface ChartData {
  options: EChartsCoreOption;
  height: number;
  columns: string[];
  rows: (string | number | null)[][];
  /** Where the data comes from, like "India: SIMULATED". */
  origins: string;
}

@Component({
  selector: 'app-chart-card',
  imports: [ErrorState, Loading, NgxEchartsDirective],
  template: `
    <h4>{{ heading() }}</h4>
    @if (data().rows.length > 0) {
      <p class="credit">Data: {{ data().origins }}</p>
      <div
        echarts
        role="img"
        [attr.aria-label]="heading() + '. The table below has the same data.'"
        [options]="data().options"
        [initOpts]="{ renderer: 'svg' }"
        [style.height.px]="data().height"
        (chartClick)="click($event)"
      ></div>
      @if (note()) {
        <p class="credit">{{ note() }}</p>
      }
      <details>
        <summary>Table</summary>
        <div class="table-scroll">
          <table class="table" [attr.aria-label]="heading()">
            <thead>
              <tr>
                @for (column of data().columns; track column) {
                  <th scope="col">{{ column }}</th>
                }
              </tr>
            </thead>
            <tbody>
              @for (row of data().rows; track $index) {
                <tr>
                  @for (value of row; track $index) {
                    <td>{{ value ?? '–' }}</td>
                  }
                </tr>
              }
            </tbody>
          </table>
        </div>
        <a [href]="'/api/v1/reports/' + view() + '.csv'" download>Download CSV</a>
      </details>
    } @else if (source().error()) {
      <app-error-state what="This chart" (retry)="source().reload()" />
    } @else if (source().isLoading() && !source().hasValue()) {
      <app-loading />
    } @else {
      <p class="credit">{{ empty() }}</p>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    details {
      font: var(--font-small);
      margin-top: 8px;
    }
    summary {
      cursor: pointer;
    }
  `,
  host: { class: 'panel card' },
  providers: [
    provideEchartsCore({ echarts: () => import('../../shared/echarts').then((m) => m.default) }),
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChartCard {
  readonly heading = input.required<string>();
  readonly data = input.required<ChartData>();
  /** The request behind the data */
  readonly source = input.required<HttpResourceRef<unknown>>();
  /** The reporting view behind it */
  readonly view = input.required<string>();
  readonly empty = input('No voyages yet. They appear when ships report where they go.');
  readonly note = input('');
  /** The name of the bar or axis label that was clicked */
  readonly picked = output<string>();

  protected click(event: ECElementEvent): void {
    const name = event.name || event.value;
    if (typeof name === 'string') this.picked.emit(name);
  }
}
