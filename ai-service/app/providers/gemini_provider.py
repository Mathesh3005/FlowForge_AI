import asyncio
from typing import Any

from google import genai
from google.genai import errors as genai_errors
from google.genai import types

from app.core.config import Settings
from app.core.exceptions import (
    ProviderInvalidResponseError,
    ProviderRateLimitError,
    ProviderTimeoutError,
    ProviderUpstreamError,
    ServiceNotReadyError,
)

_MAX_OUTPUT_TOKENS = 2048
_MAX_WORKFLOW_OUTPUT_TOKENS = 8192


class GeminiProvider:
    def __init__(self, settings: Settings, client: Any | None = None) -> None:
        if not settings.gemini_key_configured:
            raise ServiceNotReadyError()

        self._settings = settings
        self._client = (
            client
            if client is not None
            else genai.Client(
                api_key=settings.gemini_api_key.get_secret_value(),
                http_options=types.HttpOptions(
                    timeout=int(settings.gemini_timeout_seconds * 1000),
                    retry_options=types.HttpRetryOptions(attempts=1),
                ),
            )
        )

    async def generate_text(
        self,
        *,
        prompt: str,
        system_prompt: str | None = None,
    ) -> str:
        config = types.GenerateContentConfig(max_output_tokens=_MAX_OUTPUT_TOKENS)
        if system_prompt:
            config.system_instruction = system_prompt

        return await self._generate_content(prompt=prompt, config=config)

    async def generate_structured_json(
        self,
        *,
        prompt: str,
        system_prompt: str,
        response_schema: dict[str, Any],
    ) -> str:
        config = types.GenerateContentConfig(
            max_output_tokens=_MAX_WORKFLOW_OUTPUT_TOKENS,
            response_mime_type="application/json",
            response_schema=response_schema,
            system_instruction=system_prompt,
        )
        return await self._generate_content(prompt=prompt, config=config)

    async def _generate_content(self, *, prompt: str, config: Any) -> str:
        try:
            response = await asyncio.wait_for(
                self._client.aio.models.generate_content(
                    model=self._settings.gemini_model,
                    contents=prompt,
                    config=config,
                ),
                timeout=self._settings.gemini_timeout_seconds,
            )
        except (TimeoutError, asyncio.TimeoutError) as exc:
            raise ProviderTimeoutError() from exc
        except genai_errors.APIError as exc:
            if getattr(exc, "code", None) == 429:
                raise ProviderRateLimitError() from exc
            raise ProviderUpstreamError() from exc
        except Exception as exc:
            raise ProviderUpstreamError() from exc

        try:
            text = response.text
        except (AttributeError, TypeError, ValueError) as exc:
            raise ProviderInvalidResponseError() from exc

        if not isinstance(text, str) or not text.strip():
            raise ProviderInvalidResponseError()
        return text

    async def aclose(self) -> None:
        async_client = getattr(self._client, "aio", None)
        close = getattr(async_client, "aclose", None)
        if callable(close):
            await close()