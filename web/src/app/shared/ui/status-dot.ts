import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ServiceState } from '../../core/api/system-status-store';

/** Not green or red: those colours are for risk. */
@Component({
  selector: 'app-status-dot',
  template: `
    @if (state() === 'down') {
      <span class="pi pi-exclamation-triangle" aria-hidden="true"></span>
    } @else {
      <span class="dot" [class.up]="state() === 'up'" aria-hidden="true"></span>
    }
    <span>{{ name() }}: {{ state() }}</span>
  `,
  styles: `
    :host {
      align-items: center;
      display: inline-flex;
      font: var(--font-small);
      gap: 8px;
      white-space: nowrap;
    }
    .pi {
      font-size: 12px;
      width: 12px;
    }
    .dot {
      border: 2px solid var(--muted);
      border-radius: 50%;
      box-sizing: border-box;
      height: 10px;
      margin: 1px;
      width: 10px;
    }
    .up {
      background: var(--accent);
      border-color: var(--accent);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatusDot {
  readonly name = input.required<string>();
  readonly state = input.required<ServiceState>();
}
