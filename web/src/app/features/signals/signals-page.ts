import { DatePipe, DecimalPipe, PercentPipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { SignalType } from '../../core/api/models';
import { SignalStore } from '../../core/api/signal-store';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { creditedSources, SIGNAL_TYPES } from '../../shared/signals';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { SignalCredits } from '../../shared/ui/signal-credits';

const PAGE_SIZE = 50;

@Component({
  selector: 'app-signals-page',
  imports: [
    DatePipe,
    DecimalPipe,
    EmptyState,
    Loading,
    MatChipsModule,
    MatPaginatorModule,
    MatTableModule,
    OriginBadge,
    PercentPipe,
    RelativeTimePipe,
    SignalCredits,
  ],
  templateUrl: './signals-page.html',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SignalsPage {
  protected readonly store = inject(SignalStore);
  protected readonly types = SIGNAL_TYPES;
  protected readonly columns = ['type', 'severity', 'title', 'place', 'time', 'source', 'origin'];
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
  protected readonly labels = Object.fromEntries(SIGNAL_TYPES.map((t) => [t.type, t.label]));
  protected readonly byId = (_: number, row: { id: number }) => row.id;
}
