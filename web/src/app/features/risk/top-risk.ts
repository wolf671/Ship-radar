import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiClient } from '../../core/api/api-client';
import { everyMinute } from '../../shared/every-minute';
import { EmptyState } from '../../shared/ui/empty-state';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';

/** The ships with the highest scores, on their own page and on the dashboard. */
@Component({
  selector: 'app-top-risk',
  imports: [EmptyState, ErrorState, Loading, OriginBadge, RiskBadge, RouterLink],
  template: `
    @if (top.hasValue() && top.value().length > 0) {
      <table class="table" aria-label="Ships with the highest risk">
        <thead>
          <tr>
            <th scope="col">Name</th>
            <th scope="col" class="number">Score</th>
            <th scope="col">Level</th>
            <th scope="col">Origin</th>
            <th scope="col">Main reason</th>
            <th scope="col">Scored by</th>
          </tr>
        </thead>
        <tbody>
          @for (ship of top.value(); track ship.mmsi) {
            <tr>
              <td>
                <a routerLink="/" [queryParams]="{ mmsi: ship.mmsi }">{{
                  ship.name ?? 'Unnamed ship'
                }}</a>
              </td>
              <td class="number">{{ ship.risk?.riskScore?.toFixed(0) }}</td>
              <td><app-risk-badge [level]="ship.risk?.riskLevel ?? null" /></td>
              <td>
                <app-origin-badge [origin]="ship.risk?.dataOrigin ?? ship.dataOrigin" />
              </td>
              <td class="reason">{{ ship.risk?.topReason }}</td>
              <td>{{ ship.risk?.scorer }}, {{ ship.risk?.modelVersion }}</td>
            </tr>
          }
        </tbody>
      </table>
    } @else if (top.error()) {
      <app-error-state what="Scores" (retry)="top.reload()" />
    } @else if (top.hasValue()) {
      <app-empty-state title="No scores yet">
        New ships get a score in a minute. This page then shows it by itself.
      </app-empty-state>
    } @else {
      <app-loading />
    }
  `,
  styles: `
    :host {
      display: block;
    }
    .reason {
      min-width: 240px;
    }
  `,
  host: { class: 'panel card table-scroll' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TopRisk {
  protected readonly top = inject(ApiClient).topRisk();

  constructor() {
    everyMinute(() => this.top.reload());
  }
}
