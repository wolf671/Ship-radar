import { ChangeDetectionStrategy, Component } from '@angular/core';

/** The words that Open Waters AIS and its sources ask for. See docs/DATA_SOURCES.md. */
@Component({
  selector: 'app-open-waters-credit',
  template: `
    <a href="https://openwaters.io/ais/">Open Waters AIS</a>.
    <a href="https://www.aishub.net">AISHub</a>. Data delivered by
    <a href="https://www.barentswatch.no/">BarentsWatch</a>. Contains data under the Norwegian
    licence for Open Government data (<a href="https://data.norge.no/nlod/en/2.0">NLOD</a>)
    distributed by the Norwegian Coastal Administration. Contains information from the Open Waters
    AIS volunteer database, available under the
    <a href="https://opendatacommons.org/licenses/odbl/1-0/">Open Database License (ODbL) 1.0</a>.
  `,
  styles: `
    a {
      color: inherit;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OpenWatersCredit {}
