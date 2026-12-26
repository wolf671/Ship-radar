import { ChangeDetectionStrategy, Component } from '@angular/core';
import { DataOrigin } from '../../core/api/models';
import { ORIGIN_LABELS, OriginBadge } from '../../shared/ui/origin-badge';

const MEANING: Record<DataOrigin, string> = {
  LIVE_DIGITRAFFIC: 'Received live from Digitraffic: real ships around Finland.',
  LIVE_OTHER: 'Received live from any other source, such as weather or news.',
  PAID_TRIAL: 'Real data from the trial of a commercial provider. Not used yet.',
  REPLAY: 'Real data, recorded earlier and played back with the current time.',
  SIMULATED: 'Made up by our simulator: ships, storms, queues and news.',
  SYNTHETIC: 'Generated data, for example past voyages for the arrival model.',
};

/** Keep in line with docs/DATA_SOURCES.md. */
@Component({
  selector: 'app-about-page',
  imports: [OriginBadge],
  templateUrl: './about-page.html',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AboutPage {
  protected readonly origins = (Object.keys(ORIGIN_LABELS) as DataOrigin[]).map((origin) => ({
    origin,
    meaning: MEANING[origin],
  }));
}
