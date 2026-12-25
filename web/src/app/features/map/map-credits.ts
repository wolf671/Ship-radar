import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { SignalCredits } from '../../shared/ui/signal-credits';

/** The credits that the licences of the map and the data ask for. See docs/DATA_SOURCES.md. */
@Component({
  selector: 'app-map-credits',
  imports: [SignalCredits],
  template: `
    @if (online()) {
      <span
        ><a href="https://openfreemap.org">© OpenFreeMap</a>&ngsp;
        <a href="https://www.openmaptiles.org/">© OpenMapTiles</a> Data from
        <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a></span
      >
    } @else {
      <span>Land: <a href="https://www.naturalearthdata.com/">Natural Earth</a></span>
    }
    @if (ais()) {
      <span
        >AIS. Source: <a href="https://www.digitraffic.fi/en/">Fintraffic / digitraffic.fi</a>,
        license <a href="https://creativecommons.org/licenses/by/4.0/">CC 4.0 BY</a></span
      >
    }
    @if (ports()) {
      <span
        >Ports and chokepoints. Source:
        <a href="https://portwatch.imf.org">International Monetary Fund, PortWatch</a></span
      >
    }
    <app-signal-credits [sources]="signalSources()" />
  `,
  styles: `
    :host {
      background: rgb(255 255 255 / 85%);
      color: #222;
      display: flex;
      flex-wrap: wrap;
      font: 11px/1.4 var(--mat-sys-body-small-font);
      gap: 0 12px;
      padding: 2px 8px;
    }
    a {
      color: #0d47a1;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MapCredits {
  readonly online = input.required<boolean>();
  /** Live or replayed Digitraffic data is shown. */
  readonly ais = input.required<boolean>();
  readonly ports = input.required<boolean>();
  readonly signalSources = input.required<string[]>();
}
