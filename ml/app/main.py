from fastapi import FastAPI

from app.api import system
from app.core.config import settings
from app.core.logging import configure_logging

configure_logging(settings.log_level)

app = FastAPI(title="Ship Risk Radar ML API", version="0.1.0")
app.include_router(system.router)
