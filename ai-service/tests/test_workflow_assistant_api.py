import json
from typing import Any

from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import SERVICE_SECRET

CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9"


class FakeAssistantProvider:
    def __init__(self, response: str) -> None:
        self.response = response

    async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
        return "unused"

    async def generate_structured_json(self, **_: Any) -> str:
        return self.response


def assistant_client(response: str) -> TestClient:
    return TestClient(
        create_app(
            settings=Settings(
                _env_file=None,
                app_env="test",
                gemini_api_key="gemini-test-not-a-real-key",
                ai_service_shared_secret=SERVICE_SECRET,
            ),
            provider=FakeAssistantProvider(response),
        )
    )


def assistant_request() -> dict[str, Any]:
    return {
        "question": "What step follows the start?",
        "workflowContext": {
            "workflowName": "Review",
            "steps": [
                {"stepKey": "start", "name": "Start", "type": "START", "configuration": {}},
                {"stepKey": "review", "name": "Review", "type": "TASK", "configuration": {}},
            ],
            "transitions": [
                {"sourceStepKey": "start", "targetStepKey": "review", "condition": None, "priority": 0},
            ],
        },
    }


def assistant_response(references: list[str] | None = None) -> str:
    return json.dumps(
        {
            "answer": "The start step leads to the review task.",
            "keyPoints": ["The transition targets review."],
            "referencedStepKeys": references if references is not None else ["review"],
            "limitations": ["No runtime history is included."],
        }
    )


def test_assistant_route_requires_service_authentication() -> None:
    with assistant_client(assistant_response()) as client:
        response = client.post("/internal/v1/workflows/assistant", json=assistant_request())

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_assistant_route_returns_structured_answer_and_preserves_correlation_id() -> None:
    with assistant_client(assistant_response()) as client:
        response = client.post(
            "/internal/v1/workflows/assistant",
            headers={
                "Authorization": f"Bearer {SERVICE_SECRET}",
                "X-Correlation-ID": CORRELATION_ID,
            },
            json=assistant_request(),
        )

    assert response.status_code == 200
    assert response.headers["x-correlation-id"] == CORRELATION_ID
    assert response.json()["referencedStepKeys"] == ["review"]
    assert set(response.json()) == {"answer", "keyPoints", "referencedStepKeys", "limitations"}


def test_assistant_route_rejects_invalid_input_with_sanitized_validation_error() -> None:
    invalid_request = assistant_request()
    invalid_request["question"] = " "
    with assistant_client(assistant_response()) as client:
        response = client.post(
            "/internal/v1/workflows/assistant",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=invalid_request,
        )

    assert response.status_code == 400
    assert response.json()["code"] == "VALIDATION_ERROR"
    assert "question" not in response.text or "invalid" in response.text.lower()


def test_assistant_route_does_not_return_invalid_step_references() -> None:
    with assistant_client(assistant_response(["invented-step"])) as client:
        response = client.post(
            "/internal/v1/workflows/assistant",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=assistant_request(),
        )

    assert response.status_code == 502
    assert response.json()["code"] == "PROVIDER_INVALID_RESPONSE"
    assert "invented-step" not in response.text


def test_assistant_is_unavailable_without_gemini_structured_provider() -> None:
    settings = Settings(
        _env_file=None,
        ai_provider="openai",
        openai_api_key="sk-test-not-a-real-key",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    with TestClient(create_app(settings=settings, provider=FakeAssistantProvider(assistant_response()))) as client:
        response = client.post(
            "/internal/v1/workflows/assistant",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=assistant_request(),
        )

    assert response.status_code == 503
    assert response.json()["code"] == "SERVICE_NOT_READY"
