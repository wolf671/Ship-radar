import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from '@openng/optimus-ui/api';
import { beforeEach, describe, expect, it } from 'vitest';
import { AskAnswer } from '../../core/api/models';
import { errorInterceptor } from '../../core/interceptors/error-interceptor';
import { AskPage, SUGGESTIONS } from './ask-page';
import { toChart } from './chart';

const ANSWER: AskAnswer = {
  question: 'Which ports have the highest average risk?',
  sql: 'SELECT port_name, avg_risk_score FROM reporting.v_port_risk_summary',
  explanation: 'Average risk per port.',
  columns: ['port_name', 'avg_risk_score'],
  rows: [
    ['<img src=x onerror=alert(1)>', 72],
    ['Mundra', 36],
    ['Turku', null],
  ],
  truncated: false,
  dataOrigins: ['SIMULATED', 'SYNTHETIC'],
  provider: 'template',
};

describe('AskPage', () => {
  let fixture: ComponentFixture<AskPage>;
  const element = () => fixture.nativeElement as HTMLElement;
  const text = () => element().textContent!.replace(/\s+/g, ' ');
  const request = () => TestBed.inject(HttpTestingController).expectOne('/api/v1/ask');
  const type = (question: string) => {
    element().querySelector('input')!.value = question;
    element()
      .querySelector('form')!
      .dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
  };
  const answer = async (changes: Partial<AskAnswer> = {}) => {
    type('x');
    request().flush({ ...ANSWER, ...changes });
    await fixture.whenStable();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([errorInterceptor])),
        provideHttpClientTesting(),
        MessageService,
      ],
    });
    fixture = TestBed.createComponent(AskPage);
    fixture.detectChanges();
  });

  it('sends the question and ignores an empty one', () => {
    type('  ');
    TestBed.inject(HttpTestingController).expectNone('/api/v1/ask');
    type(' How many? ');
    const { method, body } = request().request;
    expect([method, body]).toEqual(['POST', { question: 'How many?' }]);
  });

  it('asks a suggestion with one click', () => {
    element().querySelector<HTMLElement>('.chip')!.click();
    fixture.detectChanges();
    expect(request().request.body).toEqual({ question: SUGGESTIONS[0] });
    expect(element().querySelector('input')!.value).toBe(SUGGESTIONS[0]);
  });

  it('shows table, chart, origins and collapsed SQL, and all of it as text', async () => {
    await answer();
    expect(element().querySelectorAll('tbody tr')).toHaveLength(3);
    expect(element().querySelector('thead')!.textContent).toContain('Avg risk score');
    expect(element().querySelectorAll('.chart li')).toHaveLength(2);
    expect(element().querySelector('img')).toBeNull();
    expect(text()).toContain('<img src=x onerror=alert(1)>');
    expect(text()).toContain('SIMULATED');
    expect(text()).toContain('SYNTHETIC');
    expect(text()).not.toContain('AI wrote');
    expect(element().querySelector('details')!.open).toBe(false);
    expect(element().querySelector('details')!.textContent).toContain(ANSWER.sql);
  });

  it('shows dates, booleans and missing values, and warns about AI and cut results', async () => {
    await answer({
      columns: ['last_seen_at', 'anomaly_flag', 'name'],
      rows: [['2026-12-26T06:30:15Z', true, null]],
      truncated: true,
      provider: 'anthropic',
    });
    expect(text()).toMatch(/2026-12-26 06:30 UTC\s*Yes\s*–/);
    expect(text()).toContain('Only the first 1 rows');
    expect(text()).toContain('AI wrote the query');
    expect(element().querySelector('.chart')).toBeNull();
  });

  it('shows why there is no answer', async () => {
    type('x');
    request().flush({ detail: 'These always work: a? b?' }, { status: 422, statusText: 'x' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(text()).toContain('No answer');
    expect(text()).toContain('These always work: a? b?');
  });
});

describe('toChart', () => {
  const chart = (columns: string[], rows: AskAnswer['rows']) =>
    toChart({ ...ANSWER, columns, rows });

  it('takes the columns in any order', () => {
    expect(
      chart(
        ['ships', 'level'],
        [
          [4, 'HIGH'],
          [1, 'LOW'],
        ],
      ),
    ).toEqual({
      title: 'Ships',
      bars: [
        { label: 'HIGH', value: 4, width: 100 },
        { label: 'LOW', value: 1, width: 25 },
      ],
      left: 0,
    });
  });

  it('draws only one text and one number column, without negative numbers', () => {
    expect(
      chart(
        ['a', 'b'],
        [
          ['x', 'y'],
          ['x', 'y'],
        ],
      ),
    ).toBeNull();
    expect(
      chart(
        ['a', 'b'],
        [
          [1, 2],
          [1, 2],
        ],
      ),
    ).toBeNull();
    expect(
      chart(
        ['a', 'b', 'c'],
        [
          ['x', 1, 2],
          ['y', 1, 2],
        ],
      ),
    ).toBeNull();
    expect(
      chart(
        ['a', 'b'],
        [
          ['x', 1],
          ['y', -1],
        ],
      ),
    ).toBeNull();
    expect(
      chart(
        ['a', 'b'],
        [
          ['x', 0],
          ['y', 0],
        ],
      ),
    ).toBeNull();
    expect(
      chart(
        ['a', 'b'],
        [
          ['x', null],
          ['y', null],
        ],
      ),
    ).toBeNull();
    expect(chart(['a', 'b'], [['x', 1]])).toBeNull();
    expect(chart(['a', 'b'], [])).toBeNull();
  });

  it('stops after 20 bars', () => {
    const result = chart(
      ['a', 'b'],
      Array.from({ length: 25 }, (_, i) => [`${i}`, i + 1]),
    )!;
    expect([result.bars.length, result.left]).toEqual([20, 5]);
  });
});
