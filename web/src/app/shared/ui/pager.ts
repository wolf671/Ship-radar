import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';

/** "1–50 of 861" with a button to each side. Hidden when everything fits on one page. */
@Component({
  selector: 'app-pager',
  template: `
    @if (last() > 0) {
      <nav [attr.aria-label]="label()">
        <!-- Not "disabled": that would take the keyboard focus away at the first and the last page -->
        <button
          type="button"
          class="icon-button"
          aria-label="Previous page"
          [attr.aria-disabled]="page() === 0"
          (click)="go(-1)"
        >
          <span class="pi pi-chevron-left" aria-hidden="true"></span>
        </button>
        <span class="numbers" aria-live="polite">{{ range() }}</span>
        <button
          type="button"
          class="icon-button"
          aria-label="Next page"
          [attr.aria-disabled]="page() === last()"
          (click)="go(1)"
        >
          <span class="pi pi-chevron-right" aria-hidden="true"></span>
        </button>
      </nav>
    }
  `,
  styles: `
    nav {
      align-items: center;
      display: flex;
      gap: 8px;
      justify-content: flex-end;
      margin-top: 8px;
    }
    [aria-disabled='true'] {
      cursor: default;
      opacity: 0.4;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Pager {
  readonly label = input.required<string>();
  readonly total = input.required<number>();
  readonly size = input.required<number>();
  /** Starts at 0. */
  readonly page = model.required<number>();

  protected readonly last = computed(() => Math.max(0, Math.ceil(this.total() / this.size()) - 1));
  protected readonly range = computed(() => {
    const start = this.page() * this.size();
    return `${start + 1}–${Math.min(start + this.size(), this.total())} of ${this.total()}`;
  });

  protected go(step: number): void {
    this.page.update((page) => Math.min(this.last(), Math.max(0, page + step)));
  }
}
