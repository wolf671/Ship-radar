import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { DataOrigin } from '../../core/api/models';
import { riskColor, riskIcon } from '../../shared/risk-colors';
import { toggle } from '../../shared/toggle';
import { ORIGIN_LABELS } from '../../shared/ui/origin-badge';
import { RiskChoice, VesselFilter } from './vessel-filter';

const LEVELS: RiskChoice[] = ['HIGH', 'MEDIUM', 'LOW', 'UNKNOWN'];

/** On its own, "LIVE" would not tell the two live sources apart. */
const CHIP_LABELS: Record<DataOrigin, string> = {
  ...ORIGIN_LABELS,
  LIVE_DIGITRAFFIC: 'LIVE Digitraffic',
  LIVE_OTHER: 'LIVE Open Waters',
};

/** Chips that choose the ships on the map. They also explain its colours. */
@Component({
  selector: 'app-filter-bar',
  template: `
    <div role="group" aria-label="Risk level">
      @for (level of levels; track level.value) {
        <button
          type="button"
          class="chip"
          [attr.aria-pressed]="filter().risk.includes(level.value)"
          (click)="toggleRisk(level.value)"
        >
          <span [class]="level.icon" [style.color]="level.color" aria-hidden="true"></span
          >{{ level.value }}
        </button>
      }
    </div>
    <div role="group" aria-label="Data origin">
      @for (origin of originChoices(); track origin.value) {
        <button
          type="button"
          class="chip"
          [attr.aria-pressed]="filter().origins.includes(origin.value)"
          (click)="toggleOrigin(origin.value)"
        >
          {{ origin.label }}
        </button>
      }
    </div>
    @if (filter().risk.length || filter().origins.length) {
      <button type="button" class="chip clear" (click)="clear()">
        <span class="pi pi-times" aria-hidden="true"></span>Clear
      </button>
    }
  `,
  styleUrl: './filter-bar.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FilterBar {
  readonly filter = model.required<VesselFilter>();
  /** Only origins that occur are offered. */
  readonly origins = input.required<DataOrigin[]>();

  protected readonly levels = LEVELS.map((value) => {
    const level = value === 'UNKNOWN' ? null : value;
    return { value, icon: riskIcon(level), color: riskColor(level) };
  });
  protected readonly originChoices = computed(() =>
    this.origins().map((value) => ({ value, label: CHIP_LABELS[value] })),
  );

  protected toggleRisk(level: RiskChoice): void {
    this.filter.update((f) => ({ ...f, risk: toggle(f.risk, level) }));
  }

  protected toggleOrigin(origin: DataOrigin): void {
    this.filter.update((f) => ({ ...f, origins: toggle(f.origins, origin) }));
  }

  protected clear(): void {
    this.filter.set({ risk: [], origins: [] });
  }
}
