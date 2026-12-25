import { ChangeDetectionStrategy, Component, computed, input, model, output } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { DataOrigin } from '../../core/api/models';
import { ORIGIN_LABELS } from '../../shared/ui/origin-badge';
import { Region, REGIONS } from './regions';
import { RiskChoice, VesselFilter } from './vessel-filter';

@Component({
  selector: 'app-filter-bar',
  imports: [MatButton, MatChipsModule],
  template: `
    <mat-chip-listbox
      multiple
      aria-label="Risk level"
      [value]="filter().risk"
      (change)="setRisk($event.value)"
    >
      @for (level of levels; track level) {
        <mat-chip-option [value]="level">
          <span class="dot" [class]="level.toLowerCase()" aria-hidden="true"></span>{{ level }}
        </mat-chip-option>
      }
    </mat-chip-listbox>
    <mat-chip-listbox
      multiple
      aria-label="Data origin"
      [value]="filter().origins"
      (change)="setOrigins($event.value)"
    >
      @for (origin of originChoices(); track origin.value) {
        <mat-chip-option [value]="origin.value">{{ origin.label }}</mat-chip-option>
      }
    </mat-chip-listbox>
    <!-- Buttons, not chips: they move the map and hide nothing -->
    <div role="group" aria-label="Go to region">
      @for (region of regions; track region.name) {
        <button matButton="outlined" (click)="regionSelect.emit(region)">{{ region.name }}</button>
      }
    </div>
  `,
  styleUrl: './filter-bar.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FilterBar {
  readonly filter = model.required<VesselFilter>();
  /** Only origins that occur are offered. */
  readonly origins = input.required<DataOrigin[]>();
  readonly regionSelect = output<Region>();

  protected readonly levels: RiskChoice[] = ['HIGH', 'MEDIUM', 'LOW', 'UNKNOWN'];
  protected readonly regions = REGIONS;
  protected readonly originChoices = computed(() =>
    this.origins().map((value) => ({ value, label: ORIGIN_LABELS[value] })),
  );

  protected setRisk(risk: RiskChoice[] | undefined): void {
    this.filter.update((f) => ({ ...f, risk: risk ?? [] }));
  }

  protected setOrigins(origins: DataOrigin[] | undefined): void {
    this.filter.update((f) => ({ ...f, origins: origins ?? [] }));
  }
}
