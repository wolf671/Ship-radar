from pathlib import Path
from typing import Literal

from pydantic import Field, SecretStr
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

    llm_provider: Literal["none", "anthropic"] = Field("none", validation_alias="LLM_PROVIDER")
    llm_model: str = Field(default="claude-haiku-5-5", validation_alias="LLM_MODEL")
    anthropic_api_key: SecretStr = Field(SecretStr(""), validation_alias="ANTHROPIC_API_KEY")
    # offline contacts nobody, so it switches the LLM off as well
    demo_mode: str = Field(default="auto", validation_alias="DEMO_MODE")
    llm_timeout_seconds: float = Field(default=8, gt=0)
    # Leaves time for the fallback after the LLM timeout. Backend waits 12 seconds
    language_timeout_seconds: float = Field(default=10, gt=0)


settings = Settings()
