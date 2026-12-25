import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { DataOrigin, Signal, SignalType } from '../../core/api/models';
import { SIGNAL_TYPES } from '../../shared/signals';
import { OriginBadge } from '../../shared/ui/origin-badge';

/** Switches the signal layers of the map on and off. */
@Component({
  selector: 'app-layer-toggles',
  imports: [MatChipsModule, OriginBadge],
  template: `
    <span id="layers-label">Signals:</span>
    <mat-chip-listbox
      multiple
      aria-labelledby="layers-label"
      aria-label="Signal layers"
      [value]="shown()"
      (change)="shown.set($event.value ?? [])"
    >
      @for (type of types; track type.type) {
        <mat-chip-option [value]="type.type">
          <span class="dot" [style.background]="type.color" aria-hidden="true"></span
          >{{ type.label }}
        </mat-chip-option>
      }
    </mat-chip-listbox>
    @for (origin of notLive(); track origin) {
      <app-origin-badge [origin]="origin" />
    }
  `,
  styles: `
    :host {
      align-items: center;
      display: flex;
      flex-wrap: wrap;
      font: var(--mat-sys-body-small);
      gap: 4px 8px;
      margin-top: 4px;
    }
    .dot {
      border: 1px solid #fff;
      border-radius: 50%;
      display: inline-block;
      height: 10px;
      margin-right: 6px;
      width: 10px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LayerToggles {
  readonly shown = model.required<SignalType[]>();
  /** The signals on the map. */
  readonly signals = input.required<Signal[]>();

  protected readonly types = SIGNAL_TYPES;
  protected readonly notLive = computed(() => {
    const origins = new Set<DataOrigin>(this.signals().map((s) => s.dataOrigin));
    return [...origins].filter((origin) => !origin.startsWith('LIVE_')).sort();
  });
}
