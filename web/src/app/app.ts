import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MatToolbar } from '@angular/material/toolbar';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ServiceState, SystemStatusStore } from './core/api/system-status-store';
import { VesselStore } from './core/api/vessel-store';
import { SseService, StreamState } from './core/sse/sse-service';
import { OriginBadge } from './shared/ui/origin-badge';
import { StatusDot } from './shared/ui/status-dot';

const STREAM_STATES: Record<StreamState, ServiceState> = {
  connecting: 'checking',
  open: 'up',
  reconnecting: 'down',
};

@Component({
  selector: 'app-root',
  imports: [
    MatButton,
    MatIconButton,
    MatToolbar,
    OriginBadge,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    StatusDot,
  ],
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
    { path: '/about', label: 'About' },
  ];

  private readonly dismissed = signal<number | undefined>(undefined);
  // ponytail: only the newest alert, until it is closed. The Risk page has the others
  protected readonly alert = computed(() => {
    const alert = this.stream.alert();
    return alert && alert.id !== this.dismissed() ? alert : undefined;
  });
  protected readonly alertName = computed(
    () =>
      this.vessels.vessels().find((v) => v.mmsi === this.alert()?.mmsi)?.name ??
      `Vessel ${this.alert()?.mmsi}`,
  );

  protected dismiss(id: number): void {
    this.dismissed.set(id);
  }
}
