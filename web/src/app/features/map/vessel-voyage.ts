import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { VesselDetail } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { KnotsPipe } from '../../shared/pipes/knots-pipe';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { heardBy } from '../../shared/signals';
import { VesselEtas } from './vessel-etas';

@Component({
  selector: 'app-vessel-voyage',
  imports: [DecimalPipe, KnotsPipe, RelativeTimePipe, VesselEtas],
  template: `
    @let v = vessel();
    <dl class="facts">
      <dt>Destination</dt>
      <dd>
        {{ v.destination ?? 'Not reported' }}
        @if (v.destLocode) {
          ({{ v.destLocode }})
        }
      </dd>
      <dt>Distance left</dt>
      <dd>
        {{
          v.remainingNm === null ? 'Distance unknown' : (v.remainingNm | number: '1.0-0') + ' nm'
        }}
      </dd>
    </dl>
    <app-vessel-etas [vessel]="v" />
    <dl class="facts">
      <dt>Speed</dt>
      <dd>{{ (live() ? live()?.sog : v.position?.sog) | knots }}</dd>
      <dt>Length</dt>
      <dd>{{ v.lengthM ? v.lengthM + ' m' : 'Not reported' }}</dd>
      @if (v.position?.source; as source) {
        <dt>Heard by</dt>
        <dd>{{ heardBy(source) }}</dd>
      }
      @if (!live()) {
        <dt>Last seen</dt>
        <dd>{{ v.position ? (v.position.ts | relativeTime) : 'More than 24 hours ago' }}</dd>
      }
    </dl>
    <p class="note">
      The blue line on the map is the track of the last 6
      {{ v.simulatedClock ? 'real hours' : 'hours' }}.
    </p>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselVoyage {
  readonly vessel = input.required<VesselDetail>();
  /** The newest values from the stream */
  readonly live = input<LiveVessel>();

  protected readonly heardBy = heardBy;
}
