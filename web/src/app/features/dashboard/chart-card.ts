import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ECElementEvent, EChartsCoreOption } from 'echarts/core';
import { NgxEchartsDirective, provideEchartsCore } from 'ngx-echarts';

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
  imports: [NgxEchartsDirective],
  template: `
    <h3>{{ heading() }}</h3>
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
      <details>
        <summary>Table</summary>
        <div class="table-scroll">
          <table [attr.aria-label]="heading()">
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
    } @else {
      <p class="credit">{{ empty() }}</p>
    }
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    h3 {
      font: var(--mat-sys-title-medium);
      margin: 0;
    }
    p {
      margin: 4px 0;
    }
    details {
      font: var(--mat-sys-body-small);
    }
    summary {
      cursor: pointer;
    }
    table {
      border-collapse: collapse;
      font-variant-numeric: tabular-nums;
    }
    th,
    td {
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      padding: 4px 12px 4px 0;
      text-align: left;
    }
  `,
  providers: [provideEchartsCore({ echarts: () => import('./echarts').then((m) => m.default) })],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChartCard {
  readonly heading = input.required<string>();
  readonly data = input.required<ChartData>();
  /** The reporting view behind it */
  readonly view = input.required<string>();
  readonly empty = input('No data yet');
  /** The name of the bar or axis label that was clicked */
  readonly picked = output<string>();

  protected click(event: ECElementEvent): void {
    const name = event.name || event.value;
    if (typeof name === 'string') this.picked.emit(name);
  }
}
