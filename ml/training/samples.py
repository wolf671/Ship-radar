"""One training example, the same for real and synthetic voyages."""

from dataclasses import dataclass
from datetime import datetime

from app.models.scoring import VesselFeatures


@dataclass(frozen=True)
class Sample:
    voyage: str
    features: VesselFeatures
    hours: float
    """The label: hours from the sample to the arrival."""
    arrived_at: datetime
    data_origin: str
    agent_eta_hours: float | None = None
    """From the port call as it was at the time of the sample."""
    typed_in: bool = False
    """The arrival time equals the ETA to the second, so it may never have been measured."""
