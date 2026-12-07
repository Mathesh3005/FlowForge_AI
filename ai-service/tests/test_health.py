from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import SERVICE_SECRET


def test_liveness_is_independent_of_provider_configuration(client: TestClient) -> None:
    response = client.get("/health/live")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_readiness_succeeds_when_configuration_and_provider_are_available(
    client: TestClient,
) -> None:
    response = client.get("/health/ready")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_readiness_reports_missing_configuration_without_disclosing_it() -> None:
    application = create_app(settings=Settings(_env_file=None))
    with TestClient(application) as client:
        response = client.get("/health/ready")

    assert response.status_code == 503
    assert response.json() == {"status": "not_ready"}
    assert "GEMINI_API_KEY" not in response.text


def test_default_provider_does_not_fall_back_to_openai() -> None:
    settings = Settings(
        _env_file=None,
        openai_api_key="sk-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    application = create_app(settings=settings)

    assert settings.ai_provider == "gemini"
    assert application.state.provider is None
    with TestClient(application) as client:
        assert client.get("/health/ready").status_code == 503


def test_liveness_remains_available_during_configuration_validation() -> None:
    application = create_app(settings=Settings(_env_file=None))
    with TestClient(application) as client:
        response = client.get("/health/live")

    assert response.status_code == 200