import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiClient } from '../../core/api/api-client';
import { Page, VesselSummary } from '../../core/api/models';
import { KnotsPipe } from '../../shared/pipes/knots-pipe';
import { EmptyState } from '../../shared/ui/empty-state';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { Pager } from '../../shared/ui/pager';
import { RiskBadge } from '../../shared/ui/risk-badge';

const PAGE_SIZE = 50;
const RELOAD_MS = 15_000;

@Component({
  selector: 'app-vessels-page',
  imports: [EmptyState, ErrorState, KnotsPipe, Loading, OriginBadge, Pager, RiskBadge, RouterLink],
  templateUrl: './vessels-page.html',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselsPage {
  protected readonly pageSize = PAGE_SIZE;
  protected readonly page = signal(0);
  protected readonly resource = inject(ApiClient).vessels(() => ({
    limit: PAGE_SIZE,
    offset: this.page() * PAGE_SIZE,
  }));
  /** Keeps the last page while the next one loads. */
  protected readonly ships = linkedSignal<
    Page<VesselSummary> | undefined,
    Page<VesselSummary> | undefined
  >({
    source: () => (this.resource.hasValue() ? this.resource.value() : undefined),
    computation: (page, previous) => page ?? previous?.value,
  });
  protected readonly rows = computed(() => this.ships()?.items ?? []);

  constructor() {
    const timer = setInterval(() => this.resource.reload(), RELOAD_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }
}
