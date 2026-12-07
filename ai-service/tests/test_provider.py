import asyncio
from types import SimpleNamespace
from typing import Any

import httpx
import pytest
from openai import APIConnectionError, APITimeoutError, AuthenticationError, RateLimitError

from app.core.config import Settings
from app.core.exceptions import (
    ProviderInvalidResponseError,
    ProviderRateLimitError,
    ProviderTimeoutError,
    ProviderUpstreamError,
)
from app.providers.openai_provider import OpenAIProvider


class FakeResponses:
    def __init__(self, result: Any = None, error: Exception | None = None) -> None:
        self.result = result
        self.error = error
        self.kwargs: dict[str, Any] | None = None

    async def create(self, **kwargs: Any) -> Any:
        self.kwargs = kwargs
        if self.error is not None:
            raise self.error
        return self.result


class FakeOpenAIClient:
    def __init__(self, responses: FakeResponses) -> None:
        self.responses = responses


def provider_for(result: Any = None, error: Exception | None = None) -> tuple[OpenAIProvider, FakeResponses]:
    responses = FakeResponses(result=result, error=error)
    settings = Settings(
        _env_file=None,
        openai_api_key="sk-test-not-a-real-key",
    )
    return OpenAIProvider(settings, client=FakeOpenAIClient(responses)), responses


def test_provider_uses_responses_api_and_configured_model() -> None:
    provider, responses = provider_for(SimpleNamespace(output_text="hello from OpenAI"))

    result = asyncio.run(
        provider.generate_text(prompt="hello", system_prompt="Be concise.")
    )

    assert result == "hello from OpenAI"
    assert responses.kwargs == {
        "model": "gpt-4.1-mini",
        "input": [
            {"role": "system", "content": "Be concise."},
            {"role": "user", "content": "hello"},
        ],
        "timeout": 30.0,
        "max_output_tokens": 2048,
        "store": False,
    }


def test_provider_normalizes_timeout() -> None:
    request = httpx.Request("POST", "https://api.openai.com/v1/responses")
    provider, _ = provider_for(error=APITimeoutError(request=request))

    with pytest.raises(ProviderTimeoutError) as error_info:
        asyncio.run(provider.generate_text(prompt="hello"))
    assert error_info.value.status_code == 504


def test_provider_normalizes_rate_limit() -> None:
    request = httpx.Request("POST", "https://api.openai.com/v1/responses")
    response = httpx.Response(429, request=request)
    error = RateLimitError("private upstream detail", response=response, body=None)
    provider, _ = provider_for(error=error)

    with pytest.raises(ProviderRateLimitError) as error_info:
        asyncio.run(provider.generate_text(prompt="hello"))
    assert error_info.value.status_code == 429


def test_provider_normalizes_authentication_failure() -> None:
    request = httpx.Request("POST", "https://api.openai.com/v1/responses")
    response = httpx.Response(401, request=request)
    error = AuthenticationError(
        "private authentication diagnostics",
        response=response,
        body={"error": "fake key must not escape"},
    )
    provider, _ = provider_for(error=error)

    with pytest.raises(ProviderUpstreamError) as error_info:
        asyncio.run(provider.generate_text(prompt="hello"))

    assert error_info.value.status_code == 502
    assert str(error_info.value) == "The AI provider request failed."


def test_sdk_client_disables_retries_and_uses_configured_timeout(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    client_options: dict[str, Any] = {}

    class Client:
        async def close(self) -> None:
            return None

    def fake_client(**kwargs: Any) -> Client:
        client_options.update(kwargs)
        return Client()

    monkeypatch.setattr("app.providers.openai_provider.AsyncOpenAI", fake_client)
    settings = Settings(
        _env_file=None,
        openai_api_key="sk-test-not-a-real-key",
        openai_timeout_seconds=17,
    )

    OpenAIProvider(settings)

    assert client_options == {
        "api_key": "sk-test-not-a-real-key",
        "timeout": 17,
        "max_retries": 0,
    }


@pytest.mark.parametrize("output_text", [None, "", "   "])
def test_provider_rejects_empty_or_invalid_response(output_text: object) -> None:
    provider, _ = provider_for(SimpleNamespace(output_text=output_text))

    with pytest.raises(ProviderInvalidResponseError):
        asyncio.run(provider.generate_text(prompt="hello"))


def test_provider_normalizes_upstream_connection_failure() -> None:
    request = httpx.Request("POST", "https://api.openai.com/v1/responses")
    provider, _ = provider_for(error=APIConnectionError(request=request))

    with pytest.raises(ProviderUpstreamError) as error_info:
        asyncio.run(provider.generate_text(prompt="hello"))
    assert error_info.value.status_code == 502


def test_provider_normalizes_unexpected_timeout() -> None:
    provider, _ = provider_for(error=TimeoutError())

    with pytest.raises(ProviderTimeoutError):
        asyncio.run(provider.generate_text(prompt="hello"))