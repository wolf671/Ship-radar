import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ServiceState } from '../../core/api/system-status-store';

@Component({
  selector: 'app-status-dot',
  template: `
    <span class="dot" [class]="state()" aria-hidden="true"></span>
    <span>{{ name() }}: {{ state() }}</span>
  `,
  styles: `
    :host {
      align-items: center;
      display: inline-flex;
      font: var(--mat-sys-body-small);
      gap: 6px;
      white-space: nowrap;
    }
    .dot {
      background: #757575;
      border-radius: 50%;
      height: 10px;
      width: 10px;
    }
    .up {
      background: #2e7d32;
    }
    .down {
      background: #c62828;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatusDot {
  readonly name = input.required<string>();
  readonly state = input.required<ServiceState>();
}
