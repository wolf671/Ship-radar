import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { OpenWatersCredit } from '../../shared/ui/open-waters-credit';
import { SignalCredits } from '../../shared/ui/signal-credits';

/** The credits that the licences of the map and the data ask for. See docs/DATA_SOURCES.md. */
@Component({
  selector: 'app-map-credits',
  imports: [OpenWatersCredit, SignalCredits],
  template: `
    <button type="button" [attr.aria-expanded]="open()" (click)="open.set(!open())">Sources</button>
    <div [class.open]="open()">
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
          >Ships and congestion. Source:
          <a href="https://www.digitraffic.fi/en/">Fintraffic / digitraffic.fi</a>, license
          <a href="https://creativecommons.org/licenses/by/4.0/">CC 4.0 BY</a></span
        >
      }
      @if (openWaters()) {
        <span>Ships and congestion: <app-open-waters-credit /></span>
      }
      @if (ports()) {
        <span
          >Ports and chokepoints. Source:
          <a href="https://portwatch.imf.org">International Monetary Fund, PortWatch</a></span
        >
      }
      <app-signal-credits [sources]="signalSources()" />
    </div>
  `,
  styles: `
    :host {
      background: var(--glass);
      border-top-right-radius: var(--radius-control);
      color: var(--muted);
      display: block;
      font: 400 11px/1.4 var(--font);
      padding: 2px 8px;
    }
    div {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
    }
    a {
      color: inherit;
    }
    button {
      background: none;
      border: 0;
      color: inherit;
      cursor: pointer;
      display: none;
      min-height: 24px;
      padding: 0 4px;
      text-decoration: underline;
    }
    /* Licences allow one tap to the credits where there is no room */
    @media (max-width: 767px) {
      button {
        display: block;
      }
      div:not(.open) {
        display: none;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MapCredits {
  readonly online = input.required<boolean>();
  /** Live or replayed Digitraffic data is shown. */
  readonly ais = input.required<boolean>();
  /** Ships from Open Waters AIS are shown. */
  readonly openWaters = input.required<boolean>();
  readonly ports = input.required<boolean>();
  readonly signalSources = input.required<string[]>();

  protected readonly open = signal(false);

  constructor() {
    // The dock, the zoom buttons and the ship panel stay above the credits, however many lines they take
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    const observer = new ResizeObserver(() =>
      host.parentElement?.style.setProperty('--credits-height', `${host.offsetHeight}px`),
    );
    observer.observe(host);
    inject(DestroyRef).onDestroy(() => observer.disconnect());
  }
}
