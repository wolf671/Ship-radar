from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="ML_")

    log_level: str = "INFO"
    # Shorter than the 3 seconds that backend waits
    request_timeout_seconds: float = Field(default=2.5, gt=0)
    # Holds one folder per version. The last name in alphabetical order is used
    anomaly_model_dir: Path = Path(__file__).parents[2] / "models" / "anomaly"
    eta_model_dir: Path = Path(__file__).parents[2] / "models" / "eta_lgbm"
    # Name of one folder. Empty uses the newest
    eta_model_version: str = Field(default="", validation_alias="ETA_MODEL_VERSION")


settings = Settings()
