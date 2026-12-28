import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** Nothing to show, or a failure. The content says what to do next. */
@Component({
  selector: 'app-empty-state',
  template: `
    <span [class]="icon()" aria-hidden="true"></span>
    <p class="title">{{ title() }}</p>
    <div><ng-content /></div>
  `,
  styles: `
    :host {
      color: var(--muted);
      display: block;
      padding: 32px 16px;
      text-align: center;
    }
    span {
      font-size: 24px;
    }
    .title {
      color: var(--text);
      font: var(--font-title);
      margin: 8px 0;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EmptyState {
  readonly title = input.required<string>();
  readonly icon = input('pi pi-info-circle');
}
