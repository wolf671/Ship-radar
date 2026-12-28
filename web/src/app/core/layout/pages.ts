export interface PageLink {
  label: string;
  path: string;
  fragment?: string;
  icon: string;
  /** What it answers, for the menu and the search. */
  hint: string;
}

export const PAGES: PageLink[] = [
  { label: 'Live map', path: '/', icon: 'pi pi-map', hint: 'Every ship with its risk' },
  { label: 'Fleet', path: '/vessels', icon: 'icon-ship', hint: 'All ships in a table' },
  { label: 'Ports', path: '/ports', icon: 'pi pi-warehouse', hint: 'Congestion and waiting ships' },
  { label: 'Ask', path: '/ask', icon: 'pi pi-comments', hint: 'Questions in plain words' },
];

/** The menu "Insights". */
export const DASHBOARDS: PageLink[] = [
  {
    label: 'Ports at risk',
    path: '/dashboard',
    fragment: 'ports',
    icon: 'pi pi-chart-bar',
    hint: 'Which ports expect ships at risk',
  },
  {
    label: 'Average delay',
    path: '/dashboard',
    fragment: 'delay',
    icon: 'pi pi-clock',
    hint: 'By route and by chokepoint',
  },
  {
    label: 'Arrival accuracy',
    path: '/dashboard',
    fragment: 'accuracy',
    icon: 'pi pi-chart-line',
    hint: 'Predicted and actual arrivals',
  },
  {
    label: 'Coverage',
    path: '/coverage',
    icon: 'pi pi-wifi',
    hint: 'Where ships are heard, and by whom',
  },
];
export const LISTS: PageLink[] = [
  { label: 'Signals', path: '/signals', icon: 'pi pi-bolt', hint: 'Weather, disasters, news' },
  {
    label: 'Risk',
    path: '/risk',
    icon: 'pi pi-exclamation-triangle',
    hint: 'Ships with the highest scores',
  },
];
export const ABOUT: PageLink = {
  label: 'About',
  path: '/about',
  icon: 'pi pi-info-circle',
  hint: 'Data origins, sources and limits',
};
