import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { ApiClient } from '../../core/api/api-client';
import { AskValue } from '../../core/api/models';
import { errorMessage } from '../../core/interceptors/error-interceptor';
import { EmptyState } from '../../shared/ui/empty-state';
import { Loading } from '../../shared/ui/loading';
import { OriginBadge } from '../../shared/ui/origin-badge';
import { heading, toChart } from './chart';

/** These work without an LLM too. The same as in contracts/test-vectors/ask-questions.json */
export const SUGGESTIONS = [
  'Which ships have the highest risk right now?',
  'How many ships are there at each risk level?',
  'Which ports have the highest average risk?',
  'Which ports have the most ships waiting?',
  'How many ships called at Nhava Sheva each day?',
  'Which routes have the longest delays?',
  'Which ships are predicted to arrive late?',
  'Which ships behave unusually?',
];

@Component({
  selector: 'app-ask-page',
  imports: [
    EmptyState,
    Loading,
    MatButton,
    MatChipsModule,
    MatFormFieldModule,
    MatInput,
    OriginBadge,
  ],
  templateUrl: './ask-page.html',
  styleUrl: './ask-page.scss',
  host: { class: 'page' },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AskPage {
  protected readonly suggestions = SUGGESTIONS;
  protected readonly heading = heading;
  protected readonly text = signal('');
  private readonly asked = signal<{ question: string } | undefined>(undefined);
  protected readonly resource = inject(ApiClient).ask(this.asked);

  protected readonly answer = computed(() =>
    this.resource.hasValue() ? this.resource.value() : undefined,
  );
  protected readonly error = computed(() => {
    const error = this.resource.error();
    if (!error) return undefined;
    return error instanceof HttpErrorResponse ? errorMessage(error) : 'The answer is not readable';
  });
  protected readonly chart = computed(() => {
    const answer = this.answer();
    return answer ? toChart(answer) : null;
  });
  /** Columns with numbers only, to align them. */
  protected readonly numeric = computed(() => {
    const answer = this.answer();
    return (answer?.columns ?? []).map(
      (_, i) =>
        answer!.rows.some((r) => r[i] !== null) &&
        answer!.rows.every((r) => r[i] === null || typeof r[i] === 'number'),
    );
  });

  protected ask(question: string): void {
    this.text.set(question);
    if (question.trim()) this.asked.set({ question: question.trim() });
  }

  protected show(value: AskValue): string {
    if (value === null) return '–';
    if (typeof value === 'boolean') return value ? 'Yes' : 'No';
    // Times come in UTC, like 2026-12-26T06:30:00Z
    return typeof value === 'string' && /^\d{4}-\d\d-\d\dT[\d:.]+Z$/.test(value)
      ? `${value.slice(0, 10)} ${value.slice(11, 16)} UTC`
      : String(value);
  }
}
