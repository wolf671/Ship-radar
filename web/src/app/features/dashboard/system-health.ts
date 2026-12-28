import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { sourceState } from '../../shared/signals';
import { EmptyState } from '../../shared/ui/empty-state';
import { StatusDot } from '../../shared/ui/status-dot';

/** The services and the data sources, with their last success and their last error. */
@Component({
  selector: 'app-system-health',
  imports: [EmptyState, RelativeTimePipe, StatusDot],
  template: `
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
    @if (sources().length > 0) {
      <div class="table-scroll">
        <table class="table" aria-label="Data sources">
          <thead>
            <tr>
              <th scope="col">Source</th>
              <th scope="col">Last success</th>
              <th scope="col" class="number">Records</th>
              <th scope="col">Last error</th>
            </tr>
          </thead>
          <tbody>
            @for (source of sources(); track source.source) {
              <tr>
                <td><app-status-dot [name]="source.source" [state]="state(source)" /></td>
                <td>{{ source.lastSuccessAt | relativeTime }}</td>
                <td class="number">{{ source.recordsLastRun ?? '–' }}</td>
                <td>
                  @if (source.lastError) {
                    {{ source.lastError }} ({{ source.lastErrorAt | relativeTime }})
                  } @else {
                    None
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    } @else {
      <app-empty-state title="No data source has reported yet">
        After a start, the first reports take about a minute. This list then shows them by itself.
      </app-empty-state>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    .services {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 24px;
      margin-bottom: 8px;
    }
  `,
  host: { class: 'panel card' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SystemHealth {
  protected readonly store = inject(SystemStatusStore);
  protected readonly sources = computed(() => this.store.status()?.dataSources ?? []);
  protected readonly state = sourceState;
}
