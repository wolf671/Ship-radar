from fastapi import FastAPI

from app.api import language, scoring, system
from app.core.config import settings
from app.core.logging import configure_logging
from app.core.timeout import TimeoutMiddleware
from app.llm.client import create_client
from app.services import anomaly_model, eta_model

configure_logging(settings.log_level)

app = FastAPI(title="Ship Risk Radar ML API", version="0.4.0")
app.state.anomaly_model = anomaly_model.load(settings.anomaly_model_dir)
app.state.eta_model = eta_model.load(settings.eta_model_dir, settings.eta_model_version)
app.state.llm = create_client(settings)
app.add_middleware(
    TimeoutMiddleware,
    seconds=settings.request_timeout_seconds,
    longer=dict.fromkeys(language.PATHS, settings.language_timeout_seconds),
)
app.include_router(system.router)
app.include_router(scoring.router)
app.include_router(language.router)
