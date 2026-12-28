import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { EmptyState } from './empty-state';

/** Something did not load. In neutral colours: red means high risk. */
@Component({
  selector: 'app-error-state',
  imports: [EmptyState],
  template: `
    <app-empty-state [title]="what() + ' could not be loaded'" icon="pi pi-exclamation-triangle">
      <p>Check that the app is running, then try again.</p>
      <button type="button" class="button" (click)="retry.emit()">Try again</button>
    </app-empty-state>
  `,
  host: { role: 'status' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ErrorState {
  /** Starts the sentence, like "Ports". */
  readonly what = input.required<string>();
  readonly retry = output<void>();
}
