import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { ApiClient } from '../../core/api/api-client';
import { everyMinute } from '../../shared/every-minute';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';

@Component({
  selector: 'app-risk-page',
  imports: [EmptyState, Loading, MatTableModule, OriginBadge, RiskBadge, RouterLink],
  template: `
    <h2>Highest risk</h2>
    @if (top.hasValue() && top.value().length > 0) {
      <div class="table-scroll">
        <table mat-table [dataSource]="top.value()" aria-label="Vessels with the highest risk">
          <ng-container matColumnDef="name">
            <th mat-header-cell *matHeaderCellDef>Name</th>
            <td mat-cell *matCellDef="let v">
              <a routerLink="/" [queryParams]="{ mmsi: v.mmsi }">{{ v.name ?? 'Unnamed vessel' }}</a>
            </td>
          </ng-container>
          <ng-container matColumnDef="score">
            <th mat-header-cell *matHeaderCellDef>Score</th>
            <td mat-cell *matCellDef="let v">{{ v.risk.riskScore.toFixed(0) }}</td>
          </ng-container>
          <ng-container matColumnDef="level">
            <th mat-header-cell *matHeaderCellDef>Level</th>
            <td mat-cell *matCellDef="let v"><app-risk-badge [level]="v.risk.riskLevel" /></td>
          </ng-container>
          <ng-container matColumnDef="reason">
            <th mat-header-cell *matHeaderCellDef>Top reason</th>
            <td mat-cell *matCellDef="let v">{{ v.risk.topReason }}</td>
          </ng-container>
          <ng-container matColumnDef="origin">
            <th mat-header-cell *matHeaderCellDef>Origin</th>
            <td mat-cell *matCellDef="let v"><app-origin-badge [origin]="v.risk.dataOrigin" /></td>
          </ng-container>
          <ng-container matColumnDef="scorer">
            <th mat-header-cell *matHeaderCellDef>Scored by</th>
            <td mat-cell *matCellDef="let v">{{ v.risk.scorer }}, {{ v.risk.modelVersion }}</td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
      </div>
    } @else if (top.isLoading()) {
      <app-loading />
    } @else if (top.error()) {
      <app-empty-state title="Scores could not be loaded">Check that backend is running.</app-empty-state>
    } @else {
      <app-empty-state title="No scores yet">No vessel was scored in the last 24 hours.</app-empty-state>
    }
  `,
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RiskPage {
  protected readonly top = inject(ApiClient).topRisk();
  protected readonly columns = ['name', 'score', 'level', 'reason', 'scorer', 'origin'];

  constructor() {
    everyMinute(() => this.top.reload());
  }
}
