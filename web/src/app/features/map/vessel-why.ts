import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { VesselDetail } from '../../core/api/models';

const PART_NAMES: Record<string, string> = {
  congestion: 'Port congestion',
  weather: 'Weather',
  chokepoint: 'Straits and canals',
  speed_drop: 'Speed drop',
  news: 'News',
  disaster: 'Disasters',
  predicted_delay: 'Predicted delay',
};
/** Points that fill a bar: what the heaviest component can add with the default weights. */
const FULL_BAR = 21.25;

/** What is behind the score and the predicted arrival. */
@Component({
  selector: 'app-vessel-why',
  template: `
    @if (vessel().risk; as risk) {
      <h3 id="parts">What adds to the score</h3>
      <ul class="parts" aria-labelledby="parts">
        @for (part of parts(); track part.name) {
          <li>
            <span>{{ part.name }}</span>
            <span class="bar" aria-hidden="true"><span [style.width.%]="part.width"></span></span>
            <span class="numbers">{{ part.points.toFixed(1) }}</span>
          </li>
        }
      </ul>
      @if (risk.anomalyFlag) {
        <h3 id="unusual">Unusual behaviour (not part of the score)</h3>
        <ul class="anomalies" aria-labelledby="unusual">
          @for (reason of risk.anomalyReasons; track $index) {
            <li>{{ reason }}</li>
          }
        </ul>
      }
      @if (vessel().predictedEta) {
        <h3 id="why">Why this arrival</h3>
        @if (risk.etaReasons.length) {
          <p class="note">Compared with an average voyage:</p>
          <ul class="reasons" aria-labelledby="why">
            @for (reason of risk.etaReasons; track $index) {
              <li>{{ reason }}</li>
            }
          </ul>
          @if (risk.etaModelOrigin === 'SYNTHETIC') {
            <p class="note warning">
              <span class="pi pi-info-circle" aria-hidden="true"></span>
              Trained on synthetic voyages. Accuracy on real voyages has not been measured. Not for
              navigation.
            </p>
          } @else {
            <p class="note">Model trained on {{ risk.etaModelOrigin }} data. Not for navigation.</p>
          }
        } @else {
          <p class="note">
            Remaining distance at the mean speed of the last 6 hours. Not for navigation.
          </p>
        }
      }
      <p class="note">Scored by {{ risk.scorer }}, model {{ risk.modelVersion }}</p>
    } @else {
      <p>There is no score to explain yet. New ships get one in a minute.</p>
    }
  `,
  styles: `
    .parts {
      list-style: none;
      padding: 0;
    }
    .parts li {
      align-items: center;
      display: grid;
      gap: 12px;
      grid-template-columns: 130px 1fr 36px;
      padding: 5px 0;
    }
    .numbers {
      text-align: right;
    }
    /* The accent, not a risk colour: a part has points, not a level */
    .bar {
      background: var(--raised);
      border-radius: 3px;
      height: 6px;
      overflow: hidden;
    }
    .bar span {
      background: var(--accent);
      display: block;
      height: 100%;
    }
    .warning {
      background: var(--raised);
      border-radius: var(--radius-control);
      color: var(--text);
      padding: 8px 12px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselWhy {
  readonly vessel = input.required<VesselDetail>();

  protected readonly parts = computed(() => {
    const parts = Object.entries(this.vessel().risk?.components ?? {});
    const full = Math.max(FULL_BAR, ...parts.map(([, points]) => points));
    return parts
      .map(([key, points]) => ({
        name: PART_NAMES[key] ?? key,
        points,
        width: (100 * points) / full,
      }))
      .sort((a, b) => b.points - a.points || a.name.localeCompare(b.name));
  });
}
