import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { Toast } from '@openng/optimus-ui/toast';
import { AlertStore } from './core/layout/alert-store';
import { CommandPalette } from './core/layout/command-palette';
import { TopBar } from './core/layout/top-bar';
import { OriginBadge } from './shared/ui/origin-badge';

@Component({
  selector: 'app-root',
  imports: [CommandPalette, OriginBadge, RouterLink, RouterOutlet, Toast, TopBar],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  host: {
    '(document:keydown.control.k)': 'search($event)',
    '(document:keydown.meta.k)': 'search($event)',
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  protected readonly palette = signal(false);

  constructor() {
    // Shows the alerts of the stream, whatever the page
    inject(AlertStore);
  }

  protected search(event: Event): void {
    // The browser would open its own search
    event.preventDefault();
    this.palette.set(true);
  }
}
