import pytest
from pydantic import ValidationError

from app.core.config import Settings
from tests.conftest import SERVICE_SECRET


def test_valid_configuration_is_ready() -> None:
    settings = Settings(
        _env_file=None,
        app_env="test",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )

    assert settings.readiness_errors() == ()
    assert settings.ai_provider == "gemini"
    assert settings.gemini_model == "gemini-3.5-flash-lite"
    assert settings.gemini_api_key.get_secret_value() == "gemini-test-not-a-real-key"


def test_development_mock_provider_is_ready_without_external_provider_credentials() -> None:
    settings = Settings(
        _env_file=None,
        app_env="development",
        ai_provider="mock",
        ai_service_shared_secret=SERVICE_SECRET,
    )

    assert settings.readiness_errors() == ()
    assert settings.provider_model == "local-mock"


def test_production_requires_real_provider_configuration_and_rejects_mock_provider() -> None:
    with pytest.raises(ValidationError):
        Settings(
            _env_file=None,
            app_env="production",
            host="0.0.0.0",
            ai_provider="mock",
            ai_service_shared_secret=SERVICE_SECRET,
        )

    with pytest.raises(ValidationError):
        Settings(_env_file=None, app_env="production", host="0.0.0.0")


def test_uppercase_environment_names_are_loaded(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("APP_NAME", "Configured from environment")
    monkeypatch.setenv("GEMINI_MODEL", "gemini-3.1-flash-lite")
    monkeypatch.setenv("GEMINI_TIMEOUT_SECONDS", "17")
    monkeypatch.setenv("MAX_REQUEST_BODY_BYTES", "65536")

    settings = Settings(_env_file=None)

    assert settings.app_name == "Configured from environment"
    assert settings.gemini_model == "gemini-3.1-flash-lite"
    assert settings.gemini_timeout_seconds == 17
    assert settings.max_request_body_bytes == 65_536


def test_environment_variables_override_dotenv_values(
    monkeypatch: pytest.MonkeyPatch,
    tmp_path,
) -> None:
    env_file = tmp_path / "settings.env"
    env_file.write_text("AI_PROVIDER=openai\n", encoding="utf-8")
    monkeypatch.setenv("AI_PROVIDER", "gemini")

    settings = Settings(_env_file=env_file)

    assert settings.ai_provider == "gemini"


def test_missing_secrets_are_reported_without_preventing_validation_mode() -> None:
    settings = Settings(_env_file=None)

    assert settings.readiness_errors() == (
        "GEMINI_API_KEY is missing or is a placeholder.",
        "AI_SERVICE_SHARED_SECRET is missing, too short, or a placeholder.",
    )


@pytest.mark.parametrize(
    "overrides",
    [
        {"port": 0},
        {"port": 65_536},
        {"max_request_body_bytes": 0},
        {"max_request_body_bytes": 1_048_577},
        {"openai_timeout_seconds": 0},
        {"gemini_timeout_seconds": 0},
        {"gemini_model": "gemini-3.1-pro-preview"},
        {"ai_provider": "invalid"},
        {"app_env": "invalid"},
        {"log_level": "TRACE"},
    ],
)
def test_invalid_configuration_is_rejected(overrides: dict[str, object]) -> None:
    with pytest.raises(ValidationError):
        Settings(_env_file=None, **overrides)


def test_short_or_placeholder_secrets_are_not_ready() -> None:
    settings = Settings(
        _env_file=None,
        gemini_api_key="replace-with-your-key",
        ai_service_shared_secret="too-short",
    )

    assert len(settings.readiness_errors()) == 2