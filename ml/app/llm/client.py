import asyncio
import logging
from typing import Protocol

import anthropic
from pydantic import BaseModel

from app.core.config import Settings
from app.models.language import LanguageProvider

log = logging.getLogger(__name__)


class LlmClient(Protocol):
    provider: LanguageProvider

    async def complete[T: BaseModel](
        self, system: str, user: str, max_tokens: int, output: type[T]
    ) -> T | None:
        """An answer in the shape of `output`, or None when there is no usable one. Never raises.

        `system` holds only our own words. Text from others belongs in `user`.
        """
        ...


class NoopTemplateClient:
    """No LLM: the callers use their templates."""

    provider: LanguageProvider = "template"

    async def complete[T: BaseModel](
        self, system: str, user: str, max_tokens: int, output: type[T]
    ) -> T | None:
        return None


class AnthropicClient:
    provider: LanguageProvider = "anthropic"

    def __init__(self, client: anthropic.AsyncAnthropic, model: str, seconds: float) -> None:
        self.client = client
        self.model = model
        self.seconds = seconds

    async def complete[T: BaseModel](
        self, system: str, user: str, max_tokens: int, output: type[T]
    ) -> T | None:
        try:
            # The timeout of the SDK counts per read, this one counts for the whole answer
            async with asyncio.timeout(self.seconds):
                response = await self.client.messages.parse(
                    model=self.model,
                    max_tokens=max_tokens,
                    # Thinking would use up max_tokens. A temperature is not accepted by this model
                    thinking={"type": "disabled"},
                    system=system,
                    messages=[{"role": "user", "content": user}],
                    output_format=output,
                )
        # ValueError: the answer is cut off or does not fit the schema
        except (anthropic.AnthropicError, TimeoutError, ValueError) as e:
            # Its message can repeat the request or the answer
            status = getattr(e, "status_code", "")
            log.warning("No answer from the LLM: %s %s", type(e).__name__, status)
            return None
        if response.stop_reason != "end_turn":
            log.warning("The LLM stopped early: %s", response.stop_reason)
            return None
        return response.parsed_output


def create_client(settings: Settings) -> LlmClient:
    key = settings.anthropic_api_key.get_secret_value().strip()
    if settings.llm_provider == "none" or settings.demo_mode == "offline":
        return NoopTemplateClient()
    if not key:
        log.warning("LLM_PROVIDER is anthropic, but ANTHROPIC_API_KEY is empty: using templates")
        return NoopTemplateClient()
    log.info("Using the LLM %s", settings.llm_model)
    # No retries: they would not fit into the time that backend waits
    client = anthropic.AsyncAnthropic(
        api_key=key, timeout=settings.llm_timeout_seconds, max_retries=0
    )
    return AnthropicClient(client, settings.llm_model, settings.llm_timeout_seconds)
