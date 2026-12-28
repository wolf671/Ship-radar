import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  linkedSignal,
  model,
  signal,
  viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { Dialog } from '@openng/optimus-ui/dialog';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { ApiClient } from '../api/api-client';
import { VesselSummary } from '../api/models';
import { Hit, search } from './search';

/** Search on Ctrl+K. The focus stays in the field, which names the current result to screen readers. */
@Component({
  selector: 'app-command-palette',
  imports: [Dialog, OriginBadge],
  template: `
    <p-dialog
      styleClass="palette"
      position="top"
      [(visible)]="open"
      [modal]="true"
      [showHeader]="false"
      [dismissableMask]="true"
      [draggable]="false"
      [resizable]="false"
      [pt]="{ root: { 'aria-label': 'Search' } }"
      (onShow)="start()"
    >
      <div class="field">
        <span class="pi pi-search" aria-hidden="true"></span>
        <input
          #field
          type="text"
          role="combobox"
          aria-label="Search ships, ports and pages"
          aria-controls="palette-results"
          aria-expanded="true"
          aria-autocomplete="list"
          autocomplete="off"
          spellcheck="false"
          maxlength="50"
          placeholder="Ship, MMSI, port or page"
          [attr.aria-activedescendant]="hits().length ? 'palette-' + current() : null"
          [value]="query()"
          (input)="query.set(field.value)"
          (keydown)="key($event)"
        />
      </div>
      <ul id="palette-results" role="listbox" aria-label="Results">
        @for (hit of hits(); track $index) {
          @if ($index === 0 || hits()[$index - 1].group !== hit.group) {
            <li role="presentation" class="group">{{ hit.group }}</li>
          }
          <!-- The keyboard acts through the field -->
          <!-- eslint-disable-next-line @angular-eslint/template/click-events-have-key-events, @angular-eslint/template/interactive-supports-focus -->
          <li
            role="option"
            class="hit"
            [id]="'palette-' + $index"
            [attr.aria-selected]="$index === current()"
            (mousemove)="current.set($index)"
            (click)="go(hit)"
          >
            <span [class]="hit.icon" aria-hidden="true"></span>
            <span class="label">{{ hit.label }}</span>
            <small class="numbers">{{ hit.detail }}</small>
            @if (hit.origin) {
              <app-origin-badge [origin]="hit.origin" />
            }
          </li>
        }
      </ul>
      @if (hits().length === 0) {
        <p role="status">
          @if (searching()) {
            Searching
          } @else if (answer.error()) {
            Ships could not be searched. Check that the app is running.
          } @else {
            Nothing found. Try a part of the name, or an MMSI number.
          }
        </p>
      }
    </p-dialog>
  `,
  styleUrl: './command-palette.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CommandPalette {
  private readonly router = inject(Router);
  private readonly api = inject(ApiClient);
  private readonly ports = this.api.ports();
  private readonly field = viewChild.required<ElementRef<HTMLInputElement>>('field');

  readonly open = model.required<boolean>();
  protected readonly query = signal('');
  /** Follows the field after a short pause, so that not every letter is a request. */
  private readonly asked = signal('');
  protected readonly answer = this.api.vessels(() =>
    this.open() && this.asked() ? { q: this.asked(), limit: 20 } : undefined,
  );
  /** Keeps the last answer while the next one loads. */
  private readonly vessels = linkedSignal<VesselSummary[] | undefined, VesselSummary[]>({
    source: () => (this.answer.hasValue() ? this.answer.value().items : undefined),
    computation: (items, previous) => items ?? previous?.value ?? [],
  });
  protected readonly searching = computed(
    () => this.query().trim() !== this.asked() || this.answer.isLoading(),
  );
  protected readonly hits = computed(() =>
    this.open()
      ? search(this.query(), this.vessels(), this.ports.hasValue() ? this.ports.value() : [])
      : [],
  );
  /** Starts at the best result again after every letter. */
  protected readonly current = linkedSignal({ source: this.query, computation: () => 0 });

  constructor() {
    effect((onCleanup) => {
      const text = this.query().trim().slice(0, 50);
      const timer = setTimeout(() => this.asked.set(text), text ? 200 : 0);
      onCleanup(() => clearTimeout(timer));
    });
  }

  protected start(): void {
    this.query.set('');
    this.field().nativeElement.focus();
  }

  protected key(event: KeyboardEvent): void {
    const count = this.hits().length;
    const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];
    if (step && count) {
      event.preventDefault();
      this.current.update((i) => (i + step + count) % count);
      document.getElementById(`palette-${this.current()}`)?.scrollIntoView({ block: 'nearest' });
    } else if (event.key === 'Enter' && count) {
      event.preventDefault();
      this.go(this.hits()[Math.min(this.current(), count - 1)]);
    }
  }

  protected go(hit: Hit): void {
    this.open.set(false);
    void this.router.navigate([hit.path], { queryParams: hit.params, fragment: hit.fragment });
  }
}
