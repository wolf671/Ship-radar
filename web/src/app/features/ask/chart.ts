import { AskAnswer } from '../../core/api/models';

export interface Bar {
  label: string;
  value: number;
  /** Percent of the longest bar */
  width: number;
}

export interface Chart {
  title: string;
  bars: Bar[];
  /** Rows without a bar */
  left: number;
}

const MAX_BARS = 20;

/** Bars for a result with exactly one text and one number column. Negative numbers would need another kind of chart. */
export function toChart({ columns, rows }: AskAnswer): Chart | null {
  if (columns.length !== 2 || rows.length < 2) return null;
  const isAll = (type: string, column: number) =>
    rows.some((row) => row[column] !== null) &&
    rows.every((row) => row[column] === null || typeof row[column] === type);
  const number = [0, 1].find((column) => isAll('number', column) && isAll('string', 1 - column));
  if (number === undefined) return null;
  const all = rows
    .filter((row) => row[number] !== null)
    .map((row) => ({ label: String(row[1 - number] ?? '–'), value: row[number] as number }));
  const max = Math.max(...all.map((bar) => bar.value));
  if (max <= 0 || all.some((bar) => bar.value < 0)) return null;
  const bars = all.slice(0, MAX_BARS).map((bar) => ({ ...bar, width: (100 * bar.value) / max }));
  return { title: heading(columns[number]), bars, left: rows.length - bars.length };
}

/** avg_risk_score becomes "Avg risk score". */
export function heading(column: string): string {
  const text = column.replaceAll('_', ' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}
