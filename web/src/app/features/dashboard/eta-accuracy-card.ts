import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { EtaAccuracy } from '../../core/api/models';
import { originText } from './charts';

/** Fewer arrivals say too little about the model. */
const ENOUGH = 30;

@Component({
  selector: 'app-eta-accuracy-card',
  template: `
    @for (group of groups(); track group.live) {
      <h3>{{ group.live ? 'Real ships' : 'Simulated or recorded ships' }}</h3>
      @if (group.rows.length > 0) {
        <p>
          @if (!group.live) {
            This shows that the check works, not how good the model is. Queues and storms never slow
            simulated ships down, and they arrive when their crew says. The model expects delays, so
            it usually predicts them too late.
          } @else if (group.most < ENOUGH) {
            Too early to judge: at least {{ ENOUGH }} arrivals are needed.
          } @else {
            Compare both average errors: the smaller one is better.
          }
        </p>
        <div class="table-scroll">
          <table>
            <thead>
              <tr>
                <th scope="col">Predicted</th>
                <th scope="col">Arrivals</th>
                <th scope="col">Model: average error</th>
                <th scope="col">Crew: average error</th>
                <th scope="col">Model was closer</th>
                <th scope="col">Model on average</th>
              </tr>
            </thead>
            <tbody>
              @for (row of group.rows; track row.hoursBefore) {
                <tr>
                  <th scope="row">{{ row.hoursBefore }} h before</th>
                  <td>{{ row.arrivals }}</td>
                  <td>{{ row.modelErrorHours }} h</td>
                  <td>{{ row.reportedErrorHours }} h</td>
                  <td>{{ row.modelCloser }} of {{ row.arrivals }}</td>
                  <td>{{ bias(row.modelBiasHours) }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <p class="credit">Data: {{ group.origins }}</p>
      } @else {
        <p>
          No arrival to compare in the last 7 days. This needs live vessel data
          (AIS_PROVIDER=digitraffic) and a ship with a prediction that arrives.
        </p>
      }
    }
    <a href="/api/v1/reports/v_eta_accuracy.csv" download>Download every arrival as CSV</a>
  `,
  styles: `
    :host {
      display: block;
      font: var(--mat-sys-body-medium);
    }
    h3 {
      font: var(--mat-sys-title-medium);
      margin: 16px 0 0;
    }
    p {
      margin: 4px 0;
      max-width: 80ch;
    }
    table {
      border-collapse: collapse;
      font-variant-numeric: tabular-nums;
    }
    th,
    td {
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      padding: 8px 24px 8px 0;
      text-align: left;
    }
    tbody th {
      font-weight: inherit;
      white-space: nowrap;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EtaAccuracyCard {
  readonly accuracy = input.required<EtaAccuracy[]>();
  protected readonly ENOUGH = ENOUGH;

  /** Real ships always have a section, the others only when there are any. */
  protected readonly groups = computed(() =>
    [true, false]
      .map((live) => {
        const rows = this.accuracy().filter((a) => a.dataOrigin.startsWith('LIVE') === live);
        return {
          live,
          rows,
          most: Math.max(0, ...rows.map((r) => r.arrivals)),
          origins: [...new Set(rows.flatMap((r) => Object.keys(r.originMix)))]
            .map((origin) => originText({ [origin]: 1 }))
            .join(', '),
        };
      })
      .filter((group) => group.live || group.rows.length > 0),
  );

  protected bias(hours: number): string {
    if (hours === 0) return 'neither late nor early';
    return `${Math.abs(hours)} h too ${hours > 0 ? 'late' : 'early'}`;
  }
}
