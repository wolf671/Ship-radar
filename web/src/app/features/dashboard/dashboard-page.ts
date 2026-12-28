import { DatePipe, ViewportScroller } from '@angular/common';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  Injector,
  linkedSignal,
} from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ApiClient } from '../../core/api/api-client';
import { PortRisk } from '../../core/api/models';
import { SystemStatusStore } from '../../core/api/system-status-store';
import { everyMinute } from '../../shared/every-minute';
import { sourceState } from '../../shared/signals';
import { ErrorState } from '../../shared/ui/error-state';
import { Loading } from '../../shared/ui/loading';
import { ORIGIN_LABELS, OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';
import { TopRisk } from '../risk/top-risk';
import { ChartCard } from './chart-card';
import { delayChart, originText, portsChart, trendChart } from './charts';
import { EtaAccuracyCard } from './eta-accuracy-card';
import { SystemHealth } from './system-health';

@Component({
  selector: 'app-dashboard-page',
  imports: [
    ChartCard,
    DatePipe,
    ErrorState,
    EtaAccuracyCard,
    Loading,
    OriginBadge,
    RiskBadge,
    RouterLink,
    SystemHealth,
    TopRisk,
  ],
  templateUrl: './dashboard-page.html',
  styleUrl: './dashboard-page.scss',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage {
  private readonly api = inject(ApiClient);
  private readonly status = inject(SystemStatusStore).status;
  protected readonly sources = computed(() => this.status()?.dataSources ?? []);
  protected readonly healthy = computed(
    () => this.sources().filter((s) => sourceState(s) === 'up').length,
  );

  protected readonly summary = this.api.reportSummary();
  protected readonly totals = computed(() =>
    this.summary.hasValue() ? this.summary.value() : undefined,
  );
  protected readonly mix = computed(() => originText(this.totals()?.originMix ?? {}));
  protected readonly modelNote = computed(() => {
    if (!this.totals()) return '';
    const origin = this.totals()?.etaModelOrigin;
    return origin
      ? `The arrival model is trained on ${ORIGIN_LABELS[origin]} data.`
      : 'Estimated from distance and mean speed.';
  });

  protected readonly portsAtRisk = this.api.portsAtRisk();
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
  /** A simulated ship can also be SYNTHETIC, when made-up headlines count in its score. */
  protected readonly lateSimulated = computed(
    () => this.late.hasValue() && this.late.value().some((s) => !s.dataOrigin.startsWith('LIVE')),
  );

  protected readonly trend = this.api.congestionTrend(this.locode);
  private readonly days = computed(() => (this.trend.hasValue() ? this.trend.value() : []));
  protected readonly waiting = computed(() =>
    trendChart(this.days(), 'vesselsWaiting', 'Ships waiting'),
  );
  protected readonly calls = computed(() =>
    trendChart(this.days(), 'portwatchCalls', 'Port calls'),
  );

  protected readonly delays = this.api.delayByRoute();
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

  constructor() {
    everyMinute(() => this.reports.forEach((r) => r.reload()));

    // The router goes to a linked section at once, and then the charts above push it away
    const section = inject(ActivatedRoute).snapshot.fragment;
    if (!section) return;
    const scroller = inject(ViewportScroller);
    const injector = inject(Injector);
    const loaded = effect(() => {
      if (this.reports.some((r) => r.isLoading())) return;
      loaded.destroy();
      afterNextRender(() => scroller.scrollToAnchor(section), { injector });
    });
  }

  protected pick(name: string): void {
    const port = this.ports().find((p) => p.name === name);
    if (port) this.locode.set(port.locode);
  }
}
