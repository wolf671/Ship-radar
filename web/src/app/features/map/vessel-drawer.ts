import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { Tab, TabList, TabPanel, TabPanels, Tabs } from '@openng/optimus-ui/tabs';
import { Explanation, VesselDetail } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { RiskBadge } from '../../shared/ui/risk-badge';
import { VesselHistory } from './vessel-history';
import { VesselOverview } from './vessel-overview';
import { VesselVoyage } from './vessel-voyage';
import { VesselWhy } from './vessel-why';

type TabName = 'overview' | 'why' | 'voyage' | 'history';

/**
 * Everything about one ship, beside the map. Not the drawer of Optimus: that one keeps the keyboard inside, and here the
 * map stays usable.
 */
@Component({
  selector: 'app-vessel-drawer',
  imports: [
    EmptyState,
    Loading,
    OriginBadge,
    RiskBadge,
    Tab,
    TabList,
    TabPanel,
    TabPanels,
    Tabs,
    VesselHistory,
    VesselOverview,
    VesselVoyage,
    VesselWhy,
  ],
  template: `
    <header>
      @if (vessel(); as v) {
        <div>
          <h2>{{ v.name ?? 'Unnamed ship' }}</h2>
          <p>
            <span class="numbers">MMSI {{ v.mmsi }}</span>
            <app-risk-badge [level]="v.risk?.riskLevel ?? null" />
            <app-origin-badge [origin]="live()?.dataOrigin ?? v.dataOrigin" />
          </p>
        </div>
      }
      <button
        type="button"
        class="icon-button close"
        aria-label="Close ship details"
        (click)="closed.emit()"
      >
        <span class="pi pi-times" aria-hidden="true"></span>
      </button>
    </header>
    @if (vessel(); as v) {
      <p-tabs [value]="tab()" (valueChange)="show($event)">
        <p-tablist>
          @for (t of tabs; track t.name) {
            <p-tab [value]="t.name">{{ t.label }}</p-tab>
          }
        </p-tablist>
        <p-tabpanels>
          @for (t of tabs; track t.name) {
            <p-tabpanel [value]="t.name">
              @if (tab() === t.name) {
                @switch (t.name) {
                  @case ('overview') {
                    <app-vessel-overview [vessel]="v" [explanation]="explanation()" />
                  }
                  @case ('why') {
                    <app-vessel-why [vessel]="v" />
                  }
                  @case ('voyage') {
                    <app-vessel-voyage [vessel]="v" [live]="live()" />
                  }
                  @case ('history') {
                    <app-vessel-history [mmsi]="v.mmsi" />
                  }
                }
              }
            </p-tabpanel>
          }
        </p-tabpanels>
      </p-tabs>
    } @else if (failed()) {
      <app-empty-state title="Ship not available" icon="pi pi-exclamation-triangle">
        It may no longer be tracked. Close this panel and choose another ship.
      </app-empty-state>
    } @else {
      <app-loading />
    }
  `,
  styleUrl: './vessel-drawer.scss',
  host: {
    class: 'panel',
    role: 'complementary',
    'aria-label': 'Ship details',
    tabindex: '-1',
    '(keydown.escape)': 'closed.emit()',
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VesselDrawer {
  /** undefined while it loads or after it failed */
  readonly vessel = input.required<VesselDetail | undefined>();
  /** The newest values from the stream */
  readonly live = input<LiveVessel>();
  readonly explanation = input<Explanation>();
  readonly failed = input(false);
  readonly closed = output<void>();

  protected readonly tabs: { name: TabName; label: string }[] = [
    { name: 'overview', label: 'Overview' },
    { name: 'why', label: 'Why' },
    { name: 'voyage', label: 'Voyage' },
    { name: 'history', label: 'History' },
  ];
  protected readonly tab = signal<TabName>('overview');

  constructor() {
    // So that Tab continues here, and Escape closes the panel
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    afterNextRender(() => host.focus({ preventScroll: true }));
  }

  protected show(name: string | number | undefined): void {
    this.tab.set(name as TabName);
  }
}
