from functools import lru_cache
from typing import Literal

from pydantic import Field, SecretStr, field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        env_ignore_empty=True,
        extra="ignore",
    )

    app_name: str = Field(default="FlowForge AI Service", min_length=1)
    app_env: Literal["development", "test", "production"] = "development"
    host: str = Field(default="127.0.0.1", min_length=1)
    port: int = Field(default=8001, gt=0, le=65535)
    max_request_body_bytes: int = Field(default=262_144, gt=0, le=1_048_576)
    ai_provider: Literal["gemini", "openai", "mock"] = "gemini"
    gemini_api_key: SecretStr | None = None
    gemini_model: Literal[
        "gemini-3.5-flash-lite", "gemini-3.1-flash-lite"
    ] = "gemini-3.5-flash-lite"
    gemini_timeout_seconds: float = Field(default=30.0, gt=0, le=300)
    openai_api_key: SecretStr | None = None
    openai_model: str = Field(default="gpt-4.1-mini", min_length=1)
    openai_timeout_seconds: float = Field(default=30.0, gt=0, le=300)
    ai_service_shared_secret: SecretStr | None = None
    log_level: Literal["DEBUG", "INFO", "WARNING", "ERROR", "CRITICAL"] = "INFO"

    @model_validator(mode="after")
    def validate_production_settings(self) -> "Settings":
        if self.app_env == "production":
            if self.host not in {"0.0.0.0", "::"}:
                raise ValueError("Production must bind to the container network interface.")
            if self.readiness_errors():
                raise ValueError("Production requires configured AI provider credentials and service authentication.")
        return self

    @field_validator("app_name", "host", "openai_model")
    @classmethod
    def reject_blank_strings(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("must not be blank")
        return value.strip()

    @field_validator(
        "gemini_api_key", "openai_api_key", "ai_service_shared_secret", mode="before"
    )
    @classmethod
    def treat_blank_secrets_as_missing(cls, value: object) -> object:
        if isinstance(value, str) and not value.strip():
            return None
        return value

    @staticmethod
    def _is_placeholder(value: str) -> bool:
        normalized = value.strip().lower()
        return (
            normalized.startswith(("replace-", "your-", "generate-"))
            or "placeholder" in normalized
            or normalized in {"changeme", "change-me", "example"}
        )

    @property
    def openai_key_configured(self) -> bool:
        return bool(
            self.openai_api_key
            and not self._is_placeholder(self.openai_api_key.get_secret_value())
        )

    @property
    def gemini_key_configured(self) -> bool:
        return bool(
            self.gemini_api_key
            and not self._is_placeholder(self.gemini_api_key.get_secret_value())
        )

    @property
    def provider_model(self) -> str:
        if self.ai_provider == "mock":
            return "local-mock"
        return self.gemini_model if self.ai_provider == "gemini" else self.openai_model

    @property
    def service_secret_configured(self) -> bool:
        if self.ai_service_shared_secret is None:
            return False
        secret = self.ai_service_shared_secret.get_secret_value()
        return len(secret) >= 32 and not self._is_placeholder(secret)

    def readiness_errors(self) -> tuple[str, ...]:
        errors: list[str] = []
        if self.ai_provider == "mock" and self.app_env != "development":
            errors.append("The mock provider is only available in development mode.")
        elif self.ai_provider == "gemini" and not self.gemini_key_configured:
            errors.append("GEMINI_API_KEY is missing or is a placeholder.")
        elif self.ai_provider == "openai" and not self.openai_key_configured:
            errors.append("OPENAI_API_KEY is missing or is a placeholder.")
        if self.ai_provider == "openai":
            errors.append(
                "The configured AI provider does not support structured output required by workflow features."
            )
        if not self.service_secret_configured:
            errors.append("AI_SERVICE_SHARED_SECRET is missing, too short, or a placeholder.")
        return tuple(errors)


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()