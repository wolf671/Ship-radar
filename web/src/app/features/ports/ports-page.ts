import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ApiClient } from '../../core/api/api-client';
import { EmptyState } from '../../shared/ui/empty-state';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';
import { IndexCell } from './index-cell';

@Component({
  selector: 'app-ports-page',
  imports: [DatePipe, EmptyState, ErrorState, IndexCell, Loading],
  templateUrl: './ports-page.html',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PortsPage {
  private readonly api = inject(ApiClient);
  protected readonly ports = this.api.ports();
  protected readonly chokepoints = this.api.chokepoints();
}
