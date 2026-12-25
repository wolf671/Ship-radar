from fastapi.testclient import TestClient

from app.main import app


def test_health_matches_contract() -> None:
    response = TestClient(app).get("/health")

    assert response.status_code == 200
    assert response.json() == {
        "status": "ok",
        "model_loaded": app.state.anomaly_model is not None,
    }
