from fastapi import APIRouter, Request

from app.models.system import Health

router = APIRouter(tags=["system"])


@router.get("/health")
def get_health(request: Request) -> Health:
    return Health(model_loaded=request.app.state.anomaly_model is not None)
