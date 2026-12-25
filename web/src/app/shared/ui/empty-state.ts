import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'app-empty-state',
  template: `
    <p class="title">{{ title() }}</p>
    <p><ng-content /></p>
  `,
  styles: `
    :host {
      color: var(--mat-sys-on-surface-variant);
      display: block;
      padding: 32px 16px;
      text-align: center;
    }
    .title {
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-medium);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EmptyState {
  readonly title = input.required<string>();
}
