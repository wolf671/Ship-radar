import { ChangeDetectionStrategy, Component } from '@angular/core';
import { TopRisk } from './top-risk';

@Component({
  selector: 'app-risk-page',
  imports: [TopRisk],
  template: `
    <h2>Highest risk</h2>
    <p class="lead">
      The 20 ships with the highest scores, from 0 to 100. A name opens the ship on the map.
    </p>
    <app-top-risk />
  `,
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RiskPage {}
