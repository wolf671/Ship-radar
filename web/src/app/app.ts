import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatToolbar } from '@angular/material/toolbar';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ServiceState, SystemStatusStore } from './core/api/system-status-store';
import { VesselStore } from './core/api/vessel-store';
import { SseService, StreamState } from './core/sse/sse-service';
import { StatusDot } from './shared/ui/status-dot';

const STREAM_STATES: Record<StreamState, ServiceState> = {
  connecting: 'checking',
  open: 'up',
  reconnecting: 'down',
};

@Component({
  selector: 'app-root',
  imports: [MatButton, MatToolbar, RouterLink, RouterLinkActive, RouterOutlet, StatusDot],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  private readonly stream = inject(SseService);
  protected readonly system = inject(SystemStatusStore);
  protected readonly vessels = inject(VesselStore);

  protected readonly streamState = computed(() => STREAM_STATES[this.stream.state()]);
  protected readonly links = [
    { path: '/', label: 'Map' },
    { path: '/vessels', label: 'Vessels' },
    { path: '/ports', label: 'Ports' },
    { path: '/risk', label: 'Risk' },
    { path: '/signals', label: 'Signals' },
    { path: '/dashboard', label: 'Dashboard' },
    { path: '/ask', label: 'Ask' },
  ];
}
