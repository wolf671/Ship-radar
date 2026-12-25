import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatTableModule } from '@angular/material/table';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { sourceState } from '../../shared/signals';
import { EmptyState } from '../../shared/ui/empty-state';
import { StatusDot } from '../../shared/ui/status-dot';

@Component({
  selector: 'app-dashboard-page',
  imports: [EmptyState, MatTableModule, RelativeTimePipe, StatusDot],
  template: `
    <h2>Services</h2>
    <div class="services">
      <app-status-dot name="Backend" [state]="store.backend()" />
      <app-status-dot name="Database" [state]="store.database()" />
      <app-status-dot name="ML service" [state]="store.ml()" />
      @for (provider of store.status()?.providers; track provider.name) {
        <app-status-dot
          [name]="'Provider ' + provider.name"
          [state]="provider.healthy ? 'up' : 'down'"
        />
      }
    </div>

    <h2>Data sources</h2>
    @if (sources().length > 0) {
      <div class="table-scroll">
        <table mat-table [dataSource]="sources()" aria-label="Data sources">
          <ng-container matColumnDef="source">
            <th mat-header-cell *matHeaderCellDef>Source</th>
            <td mat-cell *matCellDef="let s">
              <app-status-dot [name]="s.source" [state]="state(s)" />
            </td>
          </ng-container>
          <ng-container matColumnDef="success">
            <th mat-header-cell *matHeaderCellDef>Last success</th>
            <td mat-cell *matCellDef="let s">{{ s.lastSuccessAt | relativeTime }}</td>
          </ng-container>
          <ng-container matColumnDef="records">
            <th mat-header-cell *matHeaderCellDef>Records</th>
            <td mat-cell *matCellDef="let s">{{ s.recordsLastRun ?? '–' }}</td>
          </ng-container>
          <ng-container matColumnDef="error">
            <th mat-header-cell *matHeaderCellDef>Last error</th>
            <td mat-cell *matCellDef="let s">
              @if (s.lastError) {
                {{ s.lastError }} ({{ s.lastErrorAt | relativeTime }})
              } @else {
                None
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let row; columns: columns"></tr>
        </table>
      </div>
    } @else {
      <app-empty-state title="No data sources">None has reported yet.</app-empty-state>
    }
  `,
  styles: `
    .services {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 24px;
    }
  `,
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage {
  protected readonly store = inject(SystemStatusStore);
  protected readonly sources = computed(() => this.store.status()?.dataSources ?? []);
  protected readonly state = sourceState;
  protected readonly columns = ['source', 'success', 'records', 'error'];
}
