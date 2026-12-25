import { ChangeDetectionStrategy, Component } from '@angular/core';
import { EmptyState } from '../../shared/ui/empty-state';

@Component({
  selector: 'app-ask-page',
  imports: [EmptyState],
  template: `
    <h2>Ask</h2>
    <app-empty-state title="Not available yet">
      Questions in plain language come in a later version.
    </app-empty-state>
  `,
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AskPage {}
