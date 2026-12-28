import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  output,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { BreakpointObserver } from '@angular/cdk/layout';
import { NavigationEnd, Router, RouterLink } from '@angular/router';
import { MegaMenuItem, MenuItem, MenuItemCommandEvent } from '@openng/optimus-ui/api';
import { MegaMenu } from '@openng/optimus-ui/megamenu';
import { filter, map } from 'rxjs';
import { BarPopover } from '../../shared/ui/bar-popover';
import { ThemeService } from '../theme/theme-service';
import { AlertsPopover } from './alerts-popover';
import { DataOriginPill } from './data-origin-pill';
import { HealthPopover } from './health-popover';
import { ABOUT, DASHBOARDS, LISTS, PageLink, PAGES } from './pages';

const [LIVE_MAP, FLEET, PORTS, ASK] = PAGES;
/** The page behind each item of the menu, for the highlight. */
const ITEM_PATHS = [['/'], ['/vessels'], ['/ports'], ['/dashboard', '/signals', '/risk'], ['/ask']];

const line = ({ label, path, fragment, icon, hint }: PageLink): MenuItem => ({
  label,
  icon,
  routerLink: path,
  fragment,
  hint,
});
const page = ({ label, path }: PageLink): MegaMenuItem => ({ label, routerLink: path });

@Component({
  selector: 'app-top-bar',
  imports: [
    AlertsPopover,
    BarPopover,
    DataOriginPill,
    HealthPopover,
    MegaMenu,
    NgTemplateOutlet,
    RouterLink,
  ],
  templateUrl: './top-bar.html',
  styleUrl: './top-bar.scss',
  host: { role: 'banner' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TopBar {
  private readonly router = inject(Router);
  protected readonly theme = inject(ThemeService);
  /** The user wants to search. */
  readonly searched = output<void>();

  private readonly alerts = viewChild.required(AlertsPopover);
  private readonly health = viewChild.required(HealthPopover);
  private readonly menu = viewChild.required('menu', { read: ElementRef<HTMLElement> });

  protected readonly about = ABOUT;
  protected readonly themeLabel = computed(() =>
    this.theme.theme() === 'dark' ? 'Switch to the light theme' : 'Switch to the dark theme',
  );

  private readonly path = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects.split(/[?#]/)[0]),
    ),
    { initialValue: this.router.url.split(/[?#]/)[0] },
  );
  protected readonly active = computed(() =>
    ITEM_PATHS.findIndex((paths) => paths.includes(this.path())),
  );
  /** Marks the current page for screen readers. */
  protected readonly attributes = computed(() => {
    const active = this.active();
    return {
      item: ({ context }: { context: { item: MenuItem; index: number } }) => ({
        'aria-current': context.item['page'] === active ? 'page' : null,
      }),
    };
  });

  private readonly phone = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 767px)')
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );
  protected readonly model = computed<MegaMenuItem[]>(() => {
    const pages: MegaMenuItem[] = [
      page(LIVE_MAP),
      page(FLEET),
      page(PORTS),
      {
        label: 'Insights',
        items: [
          [{ label: 'Dashboards', items: DASHBOARDS.map(line) }],
          [{ label: 'Lists', items: LISTS.map(line) }],
        ],
      },
      page(ASK),
    ];
    pages.forEach((item, i) => (item['page'] = i));
    return this.phone() ? [...pages, ...this.phoneItems()] : pages;
  });

  /** On a phone the bar has no room for these buttons. */
  private phoneItems(): MegaMenuItem[] {
    const opens =
      (panel: () => BarPopover) =>
      ({ originalEvent }: MenuItemCommandEvent) =>
        panel().openFrom(originalEvent!, this.menu().nativeElement.querySelector('[role=button]')!);
    return [
      { label: this.alerts().label(), command: opens(() => this.alerts().panel()) },
      { label: this.health().label(), command: opens(() => this.health().panel()) },
      { label: this.themeLabel(), command: () => this.theme.toggle() },
      page(ABOUT),
    ];
  }
}
