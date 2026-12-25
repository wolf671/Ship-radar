import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatTableModule } from '@angular/material/table';
import { ApiClient } from '../../core/api/api-client';
import { IndexCell } from './index-cell';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';

@Component({
  selector: 'app-ports-page',
  imports: [DatePipe, EmptyState, IndexCell, Loading, MatTableModule],
  templateUrl: './ports-page.html',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PortsPage {
  private readonly api = inject(ApiClient);
  protected readonly ports = this.api.ports();
  protected readonly chokepoints = this.api.chokepoints();
  protected readonly portColumns = ['name', 'locode', 'country', 'index'];
  protected readonly chokepointColumns = ['name', 'index', 'asOf'];
}
