import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    title: 'Map | Ship Risk Radar',
    loadComponent: () => import('./features/map/map-page').then((m) => m.MapPage),
  },
  {
    path: 'vessels',
    title: 'Vessels | Ship Risk Radar',
    loadComponent: () => import('./features/vessels/vessels-page').then((m) => m.VesselsPage),
  },
  {
    path: 'ports',
    title: 'Ports | Ship Risk Radar',
    loadComponent: () => import('./features/ports/ports-page').then((m) => m.PortsPage),
  },
  {
    path: 'risk',
    title: 'Risk | Ship Risk Radar',
    loadComponent: () => import('./features/risk/risk-page').then((m) => m.RiskPage),
  },
  {
    path: 'signals',
    title: 'Signals | Ship Risk Radar',
    loadComponent: () => import('./features/signals/signals-page').then((m) => m.SignalsPage),
  },
  {
    path: 'dashboard',
    title: 'Dashboard | Ship Risk Radar',
    loadComponent: () => import('./features/dashboard/dashboard-page').then((m) => m.DashboardPage),
  },
  {
    path: 'ask',
    title: 'Ask | Ship Risk Radar',
    loadComponent: () => import('./features/ask/ask-page').then((m) => m.AskPage),
  },
  {
    path: 'about',
    title: 'About | Ship Risk Radar',
    loadComponent: () => import('./features/about/about-page').then((m) => m.AboutPage),
  },
  { path: '**', redirectTo: '' },
];
