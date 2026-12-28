import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { VesselDetail } from '../../core/api/models';
import { delayText, etaFormat } from './voyage';

/** Rows for a list of facts: when the ship arrives. */
@Component({
  selector: 'app-vessel-etas',
  imports: [DatePipe],
  template: `
    <dl class="facts">
      @if (vessel().simulatedClock; as clock) {
        <dt>Date now</dt>
        <dd>
          {{ clock.time | date: format() : 'UTC' }} UTC
          <small>Simulated clock, {{ clock.speedup }}x speed</small>
        </dd>
      }
      <dt>Reported ETA</dt>
      <dd>
        {{
          vessel().reportedEta
            ? (vessel().reportedEta | date: format() : 'UTC') + ' UTC'
            : 'Not reported'
        }}
      </dd>
      <dt>Predicted ETA</dt>
      <dd>
        {{
          vessel().predictedEta
            ? (vessel().predictedEta | date: format() : 'UTC') + ' UTC'
            : 'Not available'
        }}
      </dd>
      @if (vessel().predictedEta && delay()) {
        <dt>Delay</dt>
        <dd>
          <strong>{{ delay() }}</strong>
        </dd>
      }
    </dl>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselEtas {
  readonly vessel = input.required<VesselDetail>();
  protected readonly format = computed(() => etaFormat(this.vessel()));
  protected readonly delay = computed(() => delayText(this.vessel()));
}
