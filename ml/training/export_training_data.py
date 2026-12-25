"""Real voyages for the ETA model: hourly samples from backend, joined to the port calls.

Reads as ml_reader, which can only SELECT. Set ML_READER_PASSWORD in .env, restart backend, then
from ml/ see how many arrivals there are:
    uv run --group training --env-file ../.env python training/export_training_data.py
"""

import os
import sys
from datetime import datetime
from pathlib import Path

import psycopg

sys.path.insert(0, str(Path(__file__).parents[1]))

from app.models.scoring import VesselFeatures  # noqa: E402
from training.samples import Sample  # noqa: E402

# The first arrival at the destination after the sample. Matching by IMO number covers port calls
# without an MMSI. eta_sample holds only live vessels, and the agent's ETA of that moment
QUERY = """
SELECT c.id, s.features, s.sampled_at, s.agent_eta, s.data_origin, c.ata, c.eta
FROM eta_sample s
LEFT JOIN vessel v ON v.mmsi = s.mmsi
CROSS JOIN LATERAL (
    SELECT id, ata, eta FROM port_call
    WHERE port_locode = s.dest_locode AND ata > s.sampled_at
      AND ata < s.sampled_at + interval '60 days'
      AND (mmsi = s.mmsi OR mmsi IS NULL AND imo = v.imo)
    ORDER BY ata LIMIT 1) c
"""


def connect() -> psycopg.Connection:
    return psycopg.connect(
        host=os.environ.get("DB_HOST", "localhost"),
        port=os.environ.get("DB_PORT", "5433"),
        dbname=os.environ.get("POSTGRES_DB", "shipradar"),
        user="ml_reader",
        password=os.environ["ML_READER_PASSWORD"],
        connect_timeout=5,
    )


def sample(
    call: int,
    features: dict,
    sampled_at: datetime,
    agent_eta: datetime | None,
    origin: str,
    ata: datetime,
    eta: datetime | None,
) -> Sample:
    return Sample(
        voyage=f"port-call-{call}",
        features=VesselFeatures.model_validate(features),
        hours=(ata - sampled_at).total_seconds() / 3600,
        arrived_at=ata,
        data_origin=origin,
        agent_eta_hours=(
            None if agent_eta is None else (agent_eta - sampled_at).total_seconds() / 3600
        ),
        typed_in=ata == eta,
    )


def export() -> list[Sample]:
    with connect() as connection:
        return [sample(*record) for record in connection.execute(QUERY)]


if __name__ == "__main__":
    samples = export()
    print(f"{len({s.voyage for s in samples})} arrivals with {len(samples)} hourly samples")
