import asyncio
from typing import Any

from openai import (
    APIConnectionError,
    APIStatusError,
    APITimeoutError,
    AsyncOpenAI,
    OpenAIError,
    RateLimitError,
)

from app.core.config import Settings
from app.core.exceptions import (
    ProviderInvalidResponseError,
    ProviderRateLimitError,
    ProviderTimeoutError,
    ProviderUpstreamError,
    ServiceNotReadyError,
)

_MAX_OUTPUT_TOKENS = 2048


class OpenAIProvider:
    def __init__(self, settings: Settings, client: Any | None = None) -> None:
        if not settings.openai_key_configured:
            raise ServiceNotReadyError()

        self._settings = settings
        self._client = (
            client
            if client is not None
            else AsyncOpenAI(
                api_key=settings.openai_api_key.get_secret_value(),
                timeout=settings.openai_timeout_seconds,
                max_retries=0,
            )
        )

    async def generate_text(
        self,
        *,
        prompt: str,
        system_prompt: str | None = None,
    ) -> str:
        messages: list[dict[str, str]] = []
        if system_prompt:
            messages.append({"role": "system", "content": system_prompt})
        messages.append({"role": "user", "content": prompt})

        try:
            response = await self._client.responses.create(
                model=self._settings.openai_model,
                input=messages,
                timeout=self._settings.openai_timeout_seconds,
                max_output_tokens=_MAX_OUTPUT_TOKENS,
                store=False,
            )
        except (APITimeoutError, asyncio.TimeoutError) as exc:
            raise ProviderTimeoutError() from exc
        except RateLimitError as exc:
            raise ProviderRateLimitError() from exc
        except (APIConnectionError, APIStatusError, OpenAIError) as exc:
            raise ProviderUpstreamError() from exc

        try:
            text = response.output_text
        except (AttributeError, TypeError, ValueError) as exc:
            raise ProviderInvalidResponseError() from exc

        if not isinstance(text, str) or not text.strip():
            raise ProviderInvalidResponseError()
        return text

    async def aclose(self) -> None:
        close = getattr(self._client, "close", None)
        if callable(close):
            await close()