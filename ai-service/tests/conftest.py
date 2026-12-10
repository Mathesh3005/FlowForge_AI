from collections.abc import Iterator

import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app

SERVICE_SECRET = "service-secret-for-tests-that-is-at-least-32-characters"


class FakeProvider:
    async def generate_text(
        self,
        *,
        prompt: str,
        system_prompt: str | None = None,
    ) -> str:
        return f"generated: {prompt}"

    async def generate_structured_json(
        self,
        *,
        prompt: str,
        system_prompt: str,
        response_schema: dict[str, object],
    ) -> str:
        return "{}"


@pytest.fixture
def settings() -> Settings:
    return Settings(
        _env_file=None,
        app_env="test",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )


@pytest.fixture
def client(settings: Settings) -> Iterator[TestClient]:
    application = create_app(settings=settings, provider=FakeProvider())
    with TestClient(application) as test_client:
        yield test_client