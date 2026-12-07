import uuid

from fastapi.testclient import TestClient

from app.core.exceptions import ProviderTimeoutError
from app.main import create_app
from tests.conftest import FakeProvider, SERVICE_SECRET


def auth_headers() -> dict[str, str]:
    return {"Authorization": f"Bearer {SERVICE_SECRET}"}


def test_request_validation_uses_sanitized_error_envelope(client: TestClient) -> None:
    private_prompt = "private prompt contents " + ("x" * 20_000)
    response = client.post(
        "/internal/v1/text/generate",
        headers=auth_headers(),
        json={"prompt": private_prompt},
    )

    assert response.status_code == 400
    body = response.json()
    assert body["code"] == "VALIDATION_ERROR"
    assert body["fieldErrors"][0]["field"] == "prompt"
    assert "private prompt contents" not in response.text
    assert body["correlationId"] == response.headers["x-correlation-id"]


def test_request_with_unknown_field_is_rejected(client: TestClient) -> None:
    response = client.post(
        "/internal/v1/text/generate",
        headers=auth_headers(),
        json={"prompt": "hello", "model": "untrusted-model"},
    )

    assert response.status_code == 400
    assert response.json()["code"] == "VALIDATION_ERROR"


def test_correlation_id_is_preserved_and_returned(client: TestClient) -> None:
    correlation_id = str(uuid.uuid4())
    response = client.post(
        "/internal/v1/text/generate",
        headers={**auth_headers(), "X-Correlation-ID": correlation_id},
        json={"prompt": "hello"},
    )

    assert response.status_code == 200
    assert response.headers["x-correlation-id"] == correlation_id


def test_invalid_correlation_id_is_replaced_with_uuid(client: TestClient) -> None:
    response = client.get("/health/live", headers={"X-Correlation-ID": "invalid"})

    assert response.status_code == 200
    assert str(uuid.UUID(response.headers["x-correlation-id"])) == response.headers[
        "x-correlation-id"
    ]
    assert response.headers["x-correlation-id"] != "invalid"


def test_provider_error_is_sanitized_for_api_client(settings) -> None:
    class FailedProvider(FakeProvider):
        async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
            raise ProviderTimeoutError()

    with TestClient(create_app(settings=settings, provider=FailedProvider())) as client:
        response = client.post(
            "/internal/v1/text/generate",
            headers=auth_headers(),
            json={"prompt": "do not log this"},
        )

    assert response.status_code == 504
    assert response.json()["code"] == "PROVIDER_TIMEOUT"
    assert "do not log this" not in response.text


def test_unexpected_error_does_not_expose_exception_message(settings) -> None:
    class BrokenProvider(FakeProvider):
        async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
            raise RuntimeError("credential=do-not-disclose prompt=private")

    with TestClient(create_app(settings=settings, provider=BrokenProvider())) as client:
        response = client.post(
            "/internal/v1/text/generate",
            headers=auth_headers(),
            json={"prompt": "private"},
        )

    assert response.status_code == 500
    assert response.json()["code"] == "INTERNAL_ERROR"
    assert "do-not-disclose" not in response.text
    assert "private" not in response.text


def test_service_credential_and_prompt_are_not_logged(client: TestClient, caplog) -> None:
    import logging

    logger = logging.getLogger("flowforge.ai")
    caplog.set_level(logging.INFO, logger="flowforge.ai")
    logger.addHandler(caplog.handler)
    authorization_header = f"Bearer {SERVICE_SECRET}"
    try:
        client.post(
            "/internal/v1/text/generate",
            headers={"Authorization": authorization_header},
            json={"prompt": "private prompt"},
        )
    finally:
        logger.removeHandler(caplog.handler)

    assert SERVICE_SECRET not in caplog.text
    assert authorization_header not in caplog.text
    assert "private prompt" not in caplog.text


def test_api_key_and_provider_exception_details_are_not_returned(settings, caplog) -> None:
    import logging

    api_key = settings.gemini_api_key.get_secret_value()

    class LeakingProvider(FakeProvider):
        async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
            raise RuntimeError(f"provider rejected {api_key}; private upstream diagnostics")

    logger = logging.getLogger("flowforge.ai")
    caplog.set_level(logging.INFO, logger="flowforge.ai")
    logger.addHandler(caplog.handler)
    try:
        with TestClient(create_app(settings=settings, provider=LeakingProvider())) as client:
            response = client.post(
                "/internal/v1/text/generate",
                headers=auth_headers(),
                json={"prompt": "hello"},
            )
    finally:
        logger.removeHandler(caplog.handler)

    assert response.status_code == 500
    assert api_key not in response.text
    assert SERVICE_SECRET not in response.text
    assert "private upstream diagnostics" not in response.text
    assert api_key not in caplog.text
    assert "private upstream diagnostics" not in caplog.text