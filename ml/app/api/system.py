from fastapi import APIRouter

from app.models.system import Health

router = APIRouter(tags=["system"])


@router.get("/health")
def get_health() -> Health:
    return Health(model_loaded=False)
