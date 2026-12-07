import asyncio
from types import SimpleNamespace
from typing import Any

import pytest
from google.genai import errors as genai_errors

from app.core.config import Settings
from app.core.exceptions import (
    ProviderInvalidResponseError,
    ProviderRateLimitError,
    ProviderTimeoutError,
    ProviderUpstreamError,
)
from app.providers.gemini_provider import GeminiProvider


class FakeModels:
    def __init__(self, result: Any = None, error: Exception | None = None) -> None:
        self.result = result
        self.error = error
        self.kwargs: dict[str, Any] | None = None

    async def generate_content(self, **kwargs: Any) -> Any:
        self.kwargs = kwargs
        if self.error is not None:
            raise self.error
        return self.result


class FakeClient:
    def __init__(self, models: FakeModels) -> None:
        self.aio = SimpleNamespace(models=models, aclose=self.aclose)

    async def aclose(self) -> None:
        return None


def provider_for(
    result: Any = None,
    error: Exception | None = None,
    *,
    timeout: float = 30,
    model: str = "gemini-3.5-flash-lite",
) -> tuple[GeminiProvider, FakeModels]:
    models = FakeModels(result=result, error=error)
    settings = Settings(
        _env_file=None,
        gemini_api_key="gemini-test-not-a-real-key",
        gemini_timeout_seconds=timeout,
        gemini_model=model,
    )
    return GeminiProvider(settings, client=FakeClient(models)), models


class FakeAPIError(genai_errors.APIError):
    def __init__(self, code: int, message: str) -> None:
        Exception.__init__(self, message)
        self.code = code


def test_provider_returns_text_with_configured_free_model() -> None:
    provider, models = provider_for(SimpleNamespace(text="Gemini response"))

    result = asyncio.run(
        provider.generate_text(prompt="synthetic prompt", system_prompt="Be concise.")
    )

    assert result == "Gemini response"
    assert models.kwargs["model"] == "gemini-3.5-flash-lite"
    assert models.kwargs["contents"] == "synthetic prompt"
    assert models.kwargs["config"].system_instruction == "Be concise."
    assert models.kwargs["config"].max_output_tokens == 2048


def test_provider_uses_the_selected_free_model() -> None:
    provider, models = provider_for(
        SimpleNamespace(text="Gemini response"),
        model="gemini-3.1-flash-lite",
    )

    asyncio.run(provider.generate_text(prompt="synthetic prompt"))

    assert models.kwargs["model"] == "gemini-3.1-flash-lite"


def test_provider_requests_structured_json_with_output_limit() -> None:
    provider, models = provider_for(SimpleNamespace(text='{"triggerType":"MANUAL"}'))
    response_schema = {"type": "OBJECT", "required": ["triggerType"]}

    result = asyncio.run(
        provider.generate_structured_json(
            prompt="synthetic workflow requirements",
            system_prompt="Return the schema only.",
            response_schema=response_schema,
        )
    )

    config = models.kwargs["config"]
    assert result == '{"triggerType":"MANUAL"}'
    assert config.response_mime_type == "application/json"
    assert config.response_schema == response_schema
    assert config.max_output_tokens == 8192
    assert config.system_instruction == "Return the schema only."


def test_sdk_client_uses_api_key_timeout_and_single_attempt(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    client_options: dict[str, Any] = {}

    def fake_client(**kwargs: Any) -> FakeClient:
        client_options.update(kwargs)
        return FakeClient(FakeModels(result=SimpleNamespace(text="ok")))

    monkeypatch.setattr("app.providers.gemini_provider.genai.Client", fake_client)
    settings = Settings(
        _env_file=None,
        gemini_api_key="gemini-test-not-a-real-key",
        gemini_timeout_seconds=17,
    )

    GeminiProvider(settings)

    http_options = client_options["http_options"]
    assert client_options["api_key"] == "gemini-test-not-a-real-key"
    assert http_options.timeout == 17_000
    assert http_options.retry_options.attempts == 1


def test_provider_normalizes_rate_limit() -> None:
    provider, _ = provider_for(error=FakeAPIError(429, "private upstream details"))

    with pytest.raises(ProviderRateLimitError) as error_info:
        asyncio.run(provider.generate_text(prompt="synthetic prompt"))

    assert error_info.value.status_code == 429
    assert "private upstream details" not in str(error_info.value)


def test_provider_normalizes_authentication_failure_without_leaking_details() -> None:
    provider, _ = provider_for(error=FakeAPIError(403, "secret key was rejected"))

    with pytest.raises(ProviderUpstreamError) as error_info:
        asyncio.run(provider.generate_text(prompt="synthetic prompt"))

    assert error_info.value.status_code == 502
    assert "secret key was rejected" not in str(error_info.value)


def test_provider_enforces_configured_timeout() -> None:
    class SlowModels(FakeModels):
        async def generate_content(self, **kwargs: Any) -> Any:
            self.kwargs = kwargs
            await asyncio.sleep(0.05)
            return SimpleNamespace(text="too late")

    models = SlowModels()
    settings = Settings(
        _env_file=None,
        gemini_api_key="gemini-test-not-a-real-key",
        gemini_timeout_seconds=0.005,
    )
    provider = GeminiProvider(settings, client=FakeClient(models))

    with pytest.raises(ProviderTimeoutError):
        asyncio.run(provider.generate_text(prompt="synthetic prompt"))


@pytest.mark.parametrize("response", [None, SimpleNamespace(text=None), SimpleNamespace(text=" ")])
def test_provider_rejects_invalid_response(response: Any) -> None:
    provider, _ = provider_for(response)

    with pytest.raises(ProviderInvalidResponseError):
        asyncio.run(provider.generate_text(prompt="synthetic prompt"))


def test_provider_sanitizes_unexpected_upstream_failure() -> None:
    provider, _ = provider_for(error=RuntimeError("private diagnostic and fake credential"))

    with pytest.raises(ProviderUpstreamError) as error_info:
        asyncio.run(provider.generate_text(prompt="synthetic prompt"))

    assert error_info.value.status_code == 502
    assert "private diagnostic" not in str(error_info.value)
    assert "fake credential" not in str(error_info.value)