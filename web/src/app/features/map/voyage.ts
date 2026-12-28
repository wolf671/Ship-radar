import { VesselDetail } from '../../core/api/models';

/** The simulated clock runs ahead of the real one, soon into another year. */
export function etaFormat(vessel: VesselDetail): string {
  return vessel.simulatedClock ? 'd MMM y, HH:mm' : 'd MMM, HH:mm';
}

/** "6 h later than reported", or null when it is not known. */
export function delayText(vessel: VesselDetail): string | null {
  const hours = vessel.risk?.delayHours ?? null;
  if (hours === null) return null;
  const size = Math.abs(hours);
  if (size < 0.5) return 'As reported';
  const text = size < 48 ? `${Math.round(size)} h` : `${Math.round(size / 24)} days`;
  return `${text} ${hours > 0 ? 'later' : 'earlier'} than reported`;
}
