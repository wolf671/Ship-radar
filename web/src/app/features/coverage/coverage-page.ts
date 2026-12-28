import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { ApiClient } from '../../core/api/api-client';
import { CoverageArea } from '../../core/api/models';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { everyMinute } from '../../shared/every-minute';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { heardBy } from '../../shared/signals';
import { EmptyState } from '../../shared/ui/empty-state';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';
import { OpenWatersCredit } from '../../shared/ui/open-waters-credit';
import { OriginBadge } from '../../shared/ui/origin-badge';

/** Where ships are heard, and by whom. */
@Component({
  selector: 'app-coverage-page',
  imports: [
    DecimalPipe,
    EmptyState,
    ErrorState,
    Loading,
    OpenWatersCredit,
    OriginBadge,
    RelativeTimePipe,
  ],
  templateUrl: './coverage-page.html',
  styles: `
    .card {
      margin-top: 16px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      align-items: center;
      display: flex;
      flex-wrap: wrap;
      gap: 4px 8px;
      white-space: nowrap;
    }
    li + li {
      margin-top: 4px;
    }
  `,
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CoveragePage {
  private readonly status = inject(SystemStatusStore).status;
  protected readonly areas = inject(ApiClient).coverage();

  /** Some receivers have several technical names, such as those of the volunteers. */
  protected receivers(sources: CoverageArea['sources']): CoverageArea['sources'] {
    const receivers = new Map<string, CoverageArea['sources'][number]>();
    for (const { source, ships, dataOrigin } of sources) {
      const name = heardBy(source);
      const known = receivers.get(name)?.ships ?? 0;
      receivers.set(name, { source: name, ships: known + ships, dataOrigin });
    }
    return [...receivers.values()].sort((a, b) => b.ships - a.ships);
  }

  /** Why no ships come from Open Waters AIS. Undefined while they do. */
  protected readonly off = computed(() => {
    const status = this.status();
    if (!status) return undefined;
    const provider = status.providers.find((p) => p.name === 'openwaters');
    if (!provider) {
      return status.demoMode === 'offline'
        ? 'The app runs in offline mode and asks nobody for live ships.'
        : 'It is not switched on. Start the app with --live.';
    }
    if (provider.healthy) return undefined;
    const error = status.dataSources.find((s) => s.source === 'openwaters')?.lastError;
    return error ?? 'It has not answered yet.';
  });

  constructor() {
    everyMinute(() => this.areas.reload());
  }
}
