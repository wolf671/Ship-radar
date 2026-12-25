import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DataOrigin } from '../../core/api/models';

export const ORIGIN_LABELS: Record<DataOrigin, string> = {
  LIVE_DIGITRAFFIC: 'LIVE',
  LIVE_OTHER: 'LIVE',
  REPLAY: 'REPLAY',
  SIMULATED: 'SIMULATED',
  SYNTHETIC: 'SYNTHETIC',
  PAID_TRIAL: 'PAID TRIAL',
};

@Component({
  selector: 'app-origin-badge',
  template: `{{ label() }}`,
  host: { class: 'badge outlined', '[class.live]': "label() === 'LIVE'" },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OriginBadge {
  readonly origin = input.required<DataOrigin>();
  protected readonly label = computed(() => ORIGIN_LABELS[this.origin()]);
}
