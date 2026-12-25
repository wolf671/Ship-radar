import { RiskLevel } from '../core/api/models';

export const RISK_COLORS: Record<RiskLevel, string> = {
  LOW: '#2e7d32',
  MEDIUM: '#f9a825',
  HIGH: '#c62828',
};

export const UNKNOWN_COLOR = '#757575';

export function riskColor(level: RiskLevel | null | undefined): string {
  return level ? RISK_COLORS[level] : UNKNOWN_COLOR;
}
