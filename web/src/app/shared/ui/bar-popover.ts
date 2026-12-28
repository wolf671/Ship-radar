import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { Popover } from '@openng/optimus-ui/popover';

/** A button of the top bar with a panel. The content marked "button" is the button's. */
@Component({
  selector: 'app-bar-popover',
  imports: [Popover],
  template: `
    <button
      #button
      type="button"
      class="icon-button"
      aria-haspopup="dialog"
      [attr.aria-label]="label()"
      [attr.aria-expanded]="open()"
      [title]="label()"
      (click)="popover().toggle($event, button)"
    >
      <ng-content select="[button]" />
    </button>
    <p-popover appendTo="body" [ariaLabel]="heading()" (onShow)="shown()" (onHide)="hidden()">
      <div #panel class="content" tabindex="-1">
        <h2>{{ heading() }}</h2>
        <ng-content />
      </div>
    </p-popover>
  `,
  styles: `
    .content {
      max-height: calc(100dvh - 2 * var(--bar-space));
      outline: none;
      overflow: auto;
    }
    h2 {
      font: var(--font-strong);
      margin: 0 0 8px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BarPopover {
  /** Of the button. Can say more than the heading, such as a count. */
  readonly label = input.required<string>();
  readonly heading = input.required<string>();

  protected readonly open = signal(false);
  protected readonly popover = viewChild.required(Popover);
  private readonly button = viewChild.required<ElementRef<HTMLElement>>('button');
  private readonly panel = viewChild.required<ElementRef<HTMLElement>>('panel');
  private opener?: HTMLElement;

  /** Opens the panel from another place: on phones the menu does this. */
  openFrom(event: Event, target: HTMLElement): void {
    this.opener = target;
    this.popover().show(event, target);
  }

  hide(): void {
    this.popover().hide();
  }

  /** The panel is at the end of the page, so Tab would not find it. */
  protected shown(): void {
    this.open.set(true);
    this.panel().nativeElement.focus();
  }

  protected hidden(): void {
    this.open.set(false);
    // Only when the focus was in the panel. A click elsewhere has already moved it
    const focused = document.activeElement;
    if (focused === document.body || this.panel().nativeElement.contains(focused)) {
      (this.opener ?? this.button().nativeElement).focus();
    }
    this.opener = undefined;
  }
}
