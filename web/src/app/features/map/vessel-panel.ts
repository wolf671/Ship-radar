import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { Explanation, VesselDetail } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { KnotsPipe } from '../../shared/pipes/knots-pipe';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';
import { RiskGauge } from './risk-gauge';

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

@Component({
  selector: 'app-vessel-panel',
  imports: [
    DatePipe,
    EmptyState,
    KnotsPipe,
    Loading,
    MatIconButton,
    OriginBadge,
    RelativeTimePipe,
    RiskBadge,
    RiskGauge,
  ],
  templateUrl: './vessel-panel.html',
  styleUrl: './vessel-panel.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselPanel {
  /** undefined while it loads or after it failed */
  readonly vessel = input.required<VesselDetail | undefined>();
  /** The newest values from the stream */
  readonly live = input<LiveVessel>();
  /** Shown in place of the main reason */
  readonly explanation = input<Explanation>();
  readonly failed = input(false);
  readonly closed = output<void>();

  /** "6 h later", "2 days earlier", or null when it is not known. */
  protected readonly delay = computed(() => {
    const hours = this.vessel()?.risk?.delayHours ?? null;
    if (hours === null) return null;
    const size = Math.abs(hours);
    if (size < 0.5) return 'as reported';
    const text = size < 48 ? `${Math.round(size)} h` : `${Math.round(size / 24)} days`;
    return `${text} ${hours > 0 ? 'later' : 'earlier'} than reported`;
  });

  protected readonly parts = computed(() => {
    const parts = Object.entries(this.vessel()?.risk?.components ?? {});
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
