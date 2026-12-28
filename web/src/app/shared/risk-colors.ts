import { RiskLevel } from '../core/api/models';

/** Tokens of src/styles/tokens.scss. The map has its own copy, see ThemeService. */
export const RISK_COLORS: Record<RiskLevel, string> = {
  LOW: 'var(--risk-low)',
  MEDIUM: 'var(--risk-medium)',
  HIGH: 'var(--risk-high)',
};

export function riskColor(level: RiskLevel | null | undefined): string {
  return level ? RISK_COLORS[level] : 'var(--risk-unknown)';
}

/** Beside the colour, for those who cannot see it. */
export function riskIcon(level: RiskLevel | null | undefined): string {
  switch (level) {
    case 'HIGH':
      return 'pi pi-exclamation-triangle';
    case 'MEDIUM':
      return 'pi pi-exclamation-circle';
    case 'LOW':
      return 'pi pi-check';
    default:
      return 'pi pi-question';
  }
}
