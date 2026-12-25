import json
from pathlib import Path

import pytest

from training.fit_anomaly import first_per_minute, read, step


def test_step() -> None:
    # 0.1 degrees north is 6 nm, in 10 minutes at 12 knots the ship explains 2 of them
    result = step((0, 60.0, 20.0, 10.0, 350.0), (600, 60.1, 20.0, 12.0, 20.0))

    assert result.speed_delta_kn == 2
    assert result.course_delta_deg == 30
    assert result.gap_minutes == 10
    assert result.distance_jump_nm == pytest.approx(4.0, abs=0.01)


def test_step_ignores_the_course_of_a_ship_that_lies_still() -> None:
    result = step((0, 60.0, 20.0, 0.1, 0.0), (60, 60.0, 20.0, None, 180.0))

    assert (result.course_delta_deg, result.distance_jump_nm) == (0, 0)


def test_reads_a_recording(tmp_path: Path) -> None:
    def line(kind: str, **payload: float) -> str:
        return json.dumps({"topic": f"vessels-v2/1/{kind}", "payload": payload})

    file = tmp_path / "r.jsonl"
    file.write_text(
        "\n".join(
            [
                line("location", time=70, lat=60, lon=20, sog=102.3, cog=360),
                line("location", time=61, lat=60, lon=20, sog=5, cog=10),
                line("location", time=10, lat=91, lon=20, sog=5, cog=10),
                line("metadata", draught=5),
                '{"topic": "vess',
            ]
        )
    )

    positions = read(file)

    assert positions == {"1": [(70, 60, 20, None, None), (61, 60, 20, 5, 10)]}
    assert first_per_minute(positions["1"]) == [(61, 60, 20, 5, 10)]
