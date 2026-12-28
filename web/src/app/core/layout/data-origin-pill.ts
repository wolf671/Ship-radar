import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { SystemStatusStore } from '../api/system-status-store';

/** On every page while the simulator runs. Neutral colours: orange means medium risk. */
@Component({
  selector: 'app-data-origin-pill',
  template: `
    @if (simulated()) {
      <p><strong>DEMO:</strong> some ships are simulated</p>
    }
  `,
  host: { role: 'status' },
  styles: `
    p {
      background: var(--text);
      border-radius: 999px;
      color: var(--surface);
      font: var(--font-small);
      margin: 0;
      padding: 3px 12px;
      white-space: nowrap;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DataOriginPill {
  private readonly status = inject(SystemStatusStore).status;
  protected readonly simulated = computed(() =>
    this.status()?.providers.some((p) => p.name === 'simulator'),
  );
}
