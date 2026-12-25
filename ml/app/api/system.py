from fastapi import APIRouter, Request

from app.models.system import Health

router = APIRouter(tags=["system"])


@router.get("/health")
def get_health(request: Request) -> Health:
    state = request.app.state
    return Health(model_loaded=bool(state.eta_model or state.anomaly_model))
