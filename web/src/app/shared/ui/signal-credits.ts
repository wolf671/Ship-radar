import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { OpenWatersCredit } from './open-waters-credit';

/** The credits that the signal sources ask for. See docs/DATA_SOURCES.md. */
@Component({
  selector: 'app-signal-credits',
  imports: [OpenWatersCredit],
  template: `
    @for (source of sources(); track source) {
      @switch (source) {
        @case ('open-meteo') {
          <span
            >Weather: <a href="https://open-meteo.com/">Weather data by Open-Meteo.com</a>, license
            <a href="https://creativecommons.org/licenses/by/4.0/">CC 4.0 BY</a></span
          >
        }
        @case ('gdacs') {
          <span>Disasters: <a href="https://www.gdacs.org/">GDACS</a></span>
        }
        @case ('gdelt') {
          <span>News: <a href="https://www.gdeltproject.org/">The GDELT Project</a></span>
        }
        @case ('portwatch') {
          <span
            >Ship counts:
            <a href="https://portwatch.imf.org">International Monetary Fund, PortWatch</a></span
          >
        }
        @case ('ais-openwaters') {
          <span>Congestion: calculated from <app-open-waters-credit /></span>
        }
        @case ('ais') {
          <span
            >Congestion: calculated from data of
            <a href="https://www.digitraffic.fi/en/">Fintraffic / digitraffic.fi</a>, license
            <a href="https://creativecommons.org/licenses/by/4.0/">CC 4.0 BY</a></span
          >
        }
      }
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
    }
    a {
      color: inherit;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SignalCredits {
  readonly sources = input.required<string[]>();
}
