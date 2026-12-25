import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatToolbar } from '@angular/material/toolbar';
import { RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [MatToolbar, RouterOutlet],
  template: `
    <mat-toolbar><h1>Ship Risk Radar</h1></mat-toolbar>
    <main><router-outlet /></main>
  `,
  styles: `
    h1 {
      font: inherit;
      margin: 0;
    }
    main {
      padding: 24px 16px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {}
