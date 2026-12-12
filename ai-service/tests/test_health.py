from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import FakeProvider, SERVICE_SECRET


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


def test_development_mock_provider_is_ready_without_external_provider_credentials() -> None:
    settings = Settings(
        _env_file=None,
        app_env="development",
        ai_provider="mock",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    application = create_app(settings=settings)

    with TestClient(application) as client:
        response = client.get("/health/ready")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_readiness_requires_every_structured_workflow_capability(settings: Settings) -> None:
    class TextOnlyProvider:
        async def generate_text(
            self,
            *,
            prompt: str,
            system_prompt: str | None = None,
        ) -> str:
            return "generated"

    application = create_app(settings=settings, provider=TextOnlyProvider())
    with TestClient(application) as client:
        response = client.get("/health/ready")

    assert response.status_code == 503
    assert response.json() == {"status": "not_ready"}


def test_structured_provider_initializes_all_required_workflow_services(
    settings: Settings,
) -> None:
    application = create_app(settings=settings, provider=FakeProvider())

    assert application.state.workflow_generation_service is not None
    assert application.state.workflow_assistant_service is not None
    assert application.state.workflow_failure_explanation_service is not None
    assert application.state.workflow_optimization_service is not None


def test_openai_is_not_ready_for_required_structured_workflow_features() -> None:
    settings = Settings(
        _env_file=None,
        app_env="test",
        ai_provider="openai",
        openai_api_key="sk-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    application = create_app(settings=settings, provider=FakeProvider())

    with TestClient(application) as client:
        response = client.get("/health/ready")

    assert response.status_code == 503
    assert response.json() == {"status": "not_ready"}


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