import { DatePipe, DecimalPipe, PercentPipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { SignalType } from '../../core/api/models';
import { SignalStore } from '../../core/api/signal-store';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { creditedSources, SIGNAL_TYPES, SignalKind } from '../../shared/signals';
import { toggle } from '../../shared/toggle';
import { EmptyState } from '../../shared/ui/empty-state';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { Pager } from '../../shared/ui/pager';
import { SignalCredits } from '../../shared/ui/signal-credits';

const PAGE_SIZE = 50;

@Component({
  selector: 'app-signals-page',
  imports: [
    DatePipe,
    DecimalPipe,
    EmptyState,
    ErrorState,
    Loading,
    OriginBadge,
    Pager,
    PercentPipe,
    RelativeTimePipe,
    RouterLink,
    SignalCredits,
  ],
  templateUrl: './signals-page.html',
  styles: `
    .card {
      margin-top: 16px;
    }
    .type {
      white-space: nowrap;
    }
    .type span {
      margin-right: 4px;
      vertical-align: -2px;
    }
    .name {
      min-width: 240px;
    }
  `,
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SignalsPage {
  protected readonly store = inject(SignalStore);
  protected readonly types = SIGNAL_TYPES;
  protected readonly pageSize = PAGE_SIZE;

  /** An empty list means all. */
  protected readonly selected = signal<SignalType[]>([]);
  protected readonly filtered = computed(() => {
    const selected = this.selected();
    return this.store.signals().filter((s) => selected.length === 0 || selected.includes(s.type));
  });
  /** Back to the first page with every other filter. */
  protected readonly page = linkedSignal({ source: this.selected, computation: () => 0 });
  protected readonly rows = computed(() =>
    this.filtered().slice(this.page() * PAGE_SIZE, (this.page() + 1) * PAGE_SIZE),
  );
  protected readonly sources = computed(() => creditedSources(this.store.signals()));
  protected readonly kinds = Object.fromEntries(
    SIGNAL_TYPES.map((kind) => [kind.type, kind]),
  ) as Record<SignalType, SignalKind>;

  protected toggle(type: SignalType): void {
    this.selected.update((types) => toggle(types, type));
  }
}
