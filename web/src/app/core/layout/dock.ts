import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MenuItem } from '@openng/optimus-ui/api';
import { Dock } from '@openng/optimus-ui/dock';

export interface DockItem {
  id: string;
  label: string;
  icon: string;
  /** Missing for an item that does something instead of being on or off. */
  active?: boolean;
  /** Colour and shape of the dot, the same as on the map. */
  color?: string;
  shape?: string;
}

/** The icons at the bottom of the map. Arrow keys move between them, Enter and Space switch them. */
@Component({
  selector: 'app-dock',
  imports: [Dock],
  template: `
    <p-dock
      class="layers"
      position="bottom"
      ariaLabel="Map layers and views"
      breakpoint="1px"
      [model]="model()"
      [pt]="attributes"
    >
      <ng-template #item let-item>
        <span [class]="item.icon"></span>
        <span class="tip">{{ item.label }}</span>
        @if (item['active']) {
          <span
            class="dot"
            [style.background]="item['color']"
            [style.clip-path]="item['shape']"
          ></span>
        }
      </ng-template>
    </p-dock>
  `,
  styles: `
    .tip {
      background: var(--raised);
      border: 1px solid var(--border);
      border-radius: 6px;
      bottom: calc(100% + 4px);
      color: var(--text);
      font: 500 10px/1.4 var(--font);
      opacity: 0;
      padding: 2px 6px;
      pointer-events: none;
      position: absolute;
      transition: opacity var(--motion);
      visibility: hidden;
      white-space: nowrap;
    }
    .dot {
      background: var(--text);
      bottom: 1px;
      height: 8px;
      position: absolute;
      width: 8px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AppDock {
  readonly items = input.required<DockItem[]>();
  readonly picked = output<string>();

  protected readonly model = computed<MenuItem[]>(() =>
    this.items().map((item) => ({ ...item, command: () => this.picked.emit(item.id) })),
  );
  /** The component knows only plain menu items, so this says which ones can be on or off. */
  protected readonly attributes = {
    item: ({ context }: { context: { item: MenuItem } }) => {
      const active: boolean | undefined = context.item['active'];
      return active === undefined
        ? {}
        : { role: 'menuitemcheckbox', 'aria-checked': String(active) };
    },
  };
}
