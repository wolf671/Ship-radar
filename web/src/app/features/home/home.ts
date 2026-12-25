import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { SystemStatusStore } from '../../core/api/system-status-store';

@Component({
  selector: 'app-home',
  imports: [MatCardModule],
  providers: [SystemStatusStore],
  template: `
    <mat-card appearance="outlined">
      <mat-card-header><mat-card-title>System status</mat-card-title></mat-card-header>
      <mat-card-content>
        <ul aria-live="polite">
          @for (service of services(); track service.name) {
            <li>
              <span class="dot" [class]="service.state" aria-hidden="true"></span>
              {{ service.name }}: <strong>{{ service.state }}</strong>
            </li>
          }
        </ul>
      </mat-card-content>
    </mat-card>
  `,
  styleUrl: './home.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Home {
  private readonly store = inject(SystemStatusStore);

  protected readonly services = computed(() => [
    { name: 'Backend', state: this.store.backend() },
    { name: 'ML service', state: this.store.ml() },
  ]);
}
