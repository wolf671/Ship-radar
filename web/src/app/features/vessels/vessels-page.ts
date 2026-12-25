import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { VesselStore } from '../../core/api/vessel-store';
import { KnotsPipe } from '../../shared/pipes/knots-pipe';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';

const PAGE_SIZE = 50;

@Component({
  selector: 'app-vessels-page',
  imports: [
    EmptyState,
    KnotsPipe,
    Loading,
    MatPaginatorModule,
    MatTableModule,
    OriginBadge,
    RiskBadge,
    RouterLink,
  ],
  templateUrl: './vessels-page.html',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselsPage {
  protected readonly store = inject(VesselStore);
  protected readonly columns = ['name', 'mmsi', 'risk', 'origin', 'speed', 'length'];
  protected readonly pageSize = PAGE_SIZE;
  protected readonly page = signal(0);
  protected readonly rows = computed(() =>
    this.store.vessels().slice(this.page() * PAGE_SIZE, (this.page() + 1) * PAGE_SIZE),
  );
  protected readonly byMmsi = (_: number, vessel: { mmsi: number }) => vessel.mmsi;
}
