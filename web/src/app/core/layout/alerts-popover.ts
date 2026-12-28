import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { BarPopover } from '../../shared/ui/bar-popover';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { AlertStore } from './alert-store';

@Component({
  selector: 'app-alerts-popover',
  imports: [BarPopover, NgTemplateOutlet, OriginBadge, RelativeTimePipe, RouterLink],
  template: `
    <app-bar-popover [label]="label()" heading="Alerts">
      <ng-container button>
        <span class="pi pi-bell" aria-hidden="true"></span>
        @if (store.high().length; as count) {
          <span class="count numbers" aria-hidden="true">{{ count }}</span>
        }
      </ng-container>
      <h3>High risk now</h3>
      <ul>
        @for (entry of store.high(); track entry.mmsi) {
          <ng-container [ngTemplateOutlet]="row" [ngTemplateOutletContext]="{ $implicit: entry }" />
        } @empty {
          <li class="none">No ship is at high risk. New alerts appear here.</li>
        }
      </ul>
      @if (store.earlier().length) {
        <h3>Earlier, since you opened this page</h3>
        <ul>
          @for (entry of store.earlier(); track entry.mmsi) {
            <ng-container
              [ngTemplateOutlet]="row"
              [ngTemplateOutletContext]="{ $implicit: entry }"
            />
          }
        </ul>
      }
    </app-bar-popover>
    <ng-template #row let-entry>
      <li>
        <a routerLink="/" [queryParams]="{ mmsi: entry.mmsi }" (click)="panel().hide()">{{
          entry.name
        }}</a>
        <app-origin-badge [origin]="entry.dataOrigin" />
        @if (entry.alert; as alert) {
          <span>{{ alert.message }}</span>
          <small>{{ alert.ts | relativeTime }}</small>
        } @else {
          <span>High since before you opened this page</span>
        }
      </li>
    </ng-template>
  `,
  styles: `
    .count {
      background: var(--text);
      border-radius: 999px;
      color: var(--surface);
      font: 600 11px/16px var(--font);
      min-width: 16px;
      padding: 0 2px;
      position: absolute;
      right: 2px;
      top: 2px;
    }
    h3 {
      color: var(--muted);
      font: var(--font-small);
      margin: 8px 0 0;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      align-items: center;
      border-bottom: 1px solid var(--border);
      display: flex;
      flex-wrap: wrap;
      gap: 2px 8px;
      padding: 8px 0;
    }
    li:last-child {
      border: 0;
    }
    li > span {
      flex: 1 0 100%;
    }
    a {
      font: var(--font-strong);
    }
    .none,
    small {
      color: var(--muted);
      font: var(--font-small);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AlertsPopover {
  protected readonly store = inject(AlertStore);
  readonly panel = viewChild.required(BarPopover);

  readonly label = computed(() => {
    const count = this.store.high().length;
    return `Alerts: ${count} ${count === 1 ? 'ship' : 'ships'} at high risk`;
  });
}
