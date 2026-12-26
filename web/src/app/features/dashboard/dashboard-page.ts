import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, linkedSignal } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { ApiClient } from '../../core/api/api-client';
import { PortRisk } from '../../core/api/models';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { everyMinute } from '../../shared/every-minute';
import { RelativeTimePipe } from '../../shared/pipes/relative-time-pipe';
import { sourceState } from '../../shared/signals';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { ORIGIN_LABELS, OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';
import { StatusDot } from '../../shared/ui/status-dot';
import { RiskPage } from '../risk/risk-page';
import { ChartCard } from './chart-card';
import { delayChart, originText, portsChart, trendChart } from './charts';
import { EtaAccuracyCard } from './eta-accuracy-card';

@Component({
  selector: 'app-dashboard-page',
  imports: [
    ChartCard,
    DatePipe,
    EmptyState,
    EtaAccuracyCard,
    Loading,
    MatFormFieldModule,
    MatSelectModule,
    MatTableModule,
    OriginBadge,
    RelativeTimePipe,
    RiskBadge,
    RiskPage,
    RouterLink,
    StatusDot,
  ],
  templateUrl: './dashboard-page.html',
  styleUrl: './dashboard-page.scss',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage {
  private readonly api = inject(ApiClient);
  protected readonly store = inject(SystemStatusStore);
  protected readonly sources = computed(() => this.store.status()?.dataSources ?? []);
  protected readonly healthy = computed(
    () => this.sources().filter((s) => sourceState(s) === 'up').length,
  );
  protected readonly state = sourceState;
  protected readonly columns = ['source', 'success', 'records', 'error'];

  private readonly summary = this.api.reportSummary();
  protected readonly totals = computed(() =>
    this.summary.hasValue() ? this.summary.value() : undefined,
  );
  protected readonly mix = computed(() => originText(this.totals()?.originMix ?? {}));
  protected readonly modelNote = computed(() => {
    const origin = this.totals()?.etaModelOrigin;
    return origin
      ? `The arrival model is trained on ${ORIGIN_LABELS[origin]} data.`
      : 'Estimated from distance and mean speed.';
  });

  private readonly portsAtRisk = this.api.portsAtRisk();
  protected readonly ports = computed(() =>
    this.portsAtRisk.hasValue() ? this.portsAtRisk.value() : [],
  );
  protected readonly portsData = computed(() => portsChart(this.ports()));

  /** Starts with the port with the most ships at risk, and then stays although the order changes. */
  protected readonly locode = linkedSignal<PortRisk[], string | undefined>({
    source: this.ports,
    computation: (ports, previous) => previous?.value ?? ports[0]?.locode,
  });
  protected readonly port = computed(() => this.ports().find((p) => p.locode === this.locode()));
  protected readonly portName = computed(() => this.port()?.name ?? 'the port');
  protected readonly late = this.api.lateShips(this.locode);

  private readonly trend = this.api.congestionTrend(this.locode);
  private readonly days = computed(() => (this.trend.hasValue() ? this.trend.value() : []));
  protected readonly waiting = computed(() =>
    trendChart(this.days(), 'vesselsWaiting', 'Ships waiting'),
  );
  protected readonly calls = computed(() =>
    trendChart(this.days(), 'portwatchCalls', 'Port calls'),
  );

  private readonly delays = this.api.delayByRoute();
  private readonly groups = computed(() => (this.delays.hasValue() ? this.delays.value() : []));
  protected readonly routes = computed(() => delayChart(this.groups(), 'ROUTE'));
  protected readonly chokepoints = computed(() => delayChart(this.groups(), 'CHOKEPOINT'));

  protected readonly accuracy = this.api.etaAccuracy();

  private readonly reports = [
    this.summary,
    this.portsAtRisk,
    this.late,
    this.trend,
    this.delays,
    this.accuracy,
  ];
  protected readonly failed = computed(() => this.reports.some((r) => r.error()));

  constructor() {
    everyMinute(() => this.reports.forEach((r) => r.reload()));
  }

  protected pick(name: string): void {
    const port = this.ports().find((p) => p.name === name);
    if (port) this.locode.set(port.locode);
  }
}
