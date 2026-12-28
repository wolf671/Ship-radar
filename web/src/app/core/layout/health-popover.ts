import { ChangeDetectionStrategy, Component, computed, inject, viewChild } from '@angular/core';
import { sourceState } from '../../shared/signals';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { BarPopover } from '../../shared/ui/bar-popover';
import { StatusDot } from '../../shared/ui/status-dot';
import { ServiceState, SystemStatusStore } from '../api/system-status-store';
import { SseService, StreamState } from '../sse/sse-service';

const STREAM_STATES: Record<StreamState, ServiceState> = {
  connecting: 'checking',
  open: 'up',
  reconnecting: 'down',
};

/** One dot for everything the page depends on, with the parts behind it. */
@Component({
  selector: 'app-health-popover',
  imports: [BarPopover, RelativeTimePipe, StatusDot],
  template: `
    <app-bar-popover [label]="label()" heading="Service health">
      <ng-container button>
        @if (problems()) {
          <span class="pi pi-exclamation-triangle" aria-hidden="true"></span>
        } @else {
          <span class="dot" aria-hidden="true"></span>
        }
      </ng-container>
      <ul>
        @for (service of services(); track service.name) {
          <li><app-status-dot [name]="service.name" [state]="service.state" /></li>
        }
      </ul>
      <h3>Data sources</h3>
      <ul>
        @for (source of sources(); track source.name) {
          <li>
            <app-status-dot [name]="source.name" [state]="source.state" />
            <small>{{ source.last ? (source.last | relativeTime) : 'no data yet' }}</small>
          </li>
        } @empty {
          <li><small>Known once the backend answers</small></li>
        }
      </ul>
    </app-bar-popover>
  `,
  styles: `
    .dot {
      background: var(--accent);
      border-radius: 50%;
      height: 12px;
      width: 12px;
    }
    h3 {
      color: var(--muted);
      font: var(--font-small);
      margin: 8px 0 0;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      align-items: center;
      display: flex;
      justify-content: space-between;
      padding: 4px 0;
    }
    small {
      color: var(--muted);
      font: var(--font-small);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HealthPopover {
  private readonly system = inject(SystemStatusStore);
  private readonly stream = inject(SseService);
  readonly panel = viewChild.required(BarPopover);

  protected readonly services = computed(() => [
    { name: 'Backend', state: this.system.backend() },
    { name: 'ML service', state: this.system.ml() },
    { name: 'Database', state: this.system.database() },
    { name: 'Live stream', state: STREAM_STATES[this.stream.state()] },
  ]);
  protected readonly sources = computed(() =>
    (this.system.status()?.dataSources ?? []).map((s) => ({
      name: s.source,
      state: sourceState(s),
      last: s.lastSuccessAt,
    })),
  );
  protected readonly problems = computed(
    () => [...this.services(), ...this.sources()].filter((s) => s.state === 'down').length,
  );

  readonly label = computed(() => {
    const problems = this.problems();
    if (problems) return `Health: ${problems} ${problems === 1 ? 'problem' : 'problems'}`;
    return this.services().some((s) => s.state !== 'up') ? 'Health: checking' : 'Health: all good';
  });
}
