import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import FakeProvider, SERVICE_SECRET


def test_missing_service_credential_returns_401(client: TestClient) -> None:
    response = client.post("/internal/v1/text/generate", json={"prompt": "hello"})

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"
    assert response.headers["www-authenticate"] == "Bearer"


def test_invalid_service_credential_returns_401(client: TestClient) -> None:
    response = client.post(
        "/internal/v1/text/generate",
        headers={"Authorization": "Bearer incorrect-secret"},
        json={"prompt": "hello"},
    )

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_valid_service_credential_allows_internal_request(client: TestClient) -> None:
    response = client.post(
        "/internal/v1/text/generate",
        headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
        json={"prompt": "hello"},
    )

    assert response.status_code == 200
    assert response.json() == {
        "text": "generated: hello",
        "model": "gemini-3.5-flash-lite",
    }


@pytest.mark.parametrize("server_secret", [None, "short"])
def test_missing_or_invalid_server_secret_returns_sanitized_503(
    server_secret: str | None,
) -> None:
    settings = Settings(
        _env_file=None,
        openai_api_key="sk-test-not-a-real-key",
        ai_service_shared_secret=server_secret,
    )
    with TestClient(create_app(settings=settings, provider=FakeProvider())) as client:
        response = client.post("/internal/v1/text/generate", json={"prompt": "hello"})

    assert response.status_code == 503
    assert response.json()["code"] == "SERVICE_NOT_READY"
    assert "AI_SERVICE_SHARED_SECRET" not in response.text
    assert "secret" not in response.text.lower()