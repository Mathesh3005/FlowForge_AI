import json
from typing import Any

from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import SERVICE_SECRET

CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9"


class FakeFailureProvider:
    def __init__(self, response: str) -> None:
        self.response = response

    async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
        return "unused"

    async def generate_structured_json(self, **_: Any) -> str:
        return self.response


def explanation_response() -> str:
    return json.dumps(
        {
            "explanation": "The recorded approval attempt failed.",
            "confirmedFacts": ["The persisted error code is APPROVER_NOT_FOUND."],
            "possibleCauses": ["Hypothesis: no active approver record was found."],
            "correctiveSuggestions": ["Review the approver assignment."],
            "referencedEvidenceIds": ["attempt-evidence-1"],
            "limitations": ["No external logs were supplied."],
        }
    )


def request_body() -> dict[str, Any]:
    return {
        "question": "Why did this workflow fail?",
        "failureContext": {
            "workflow": {"versionNumber": 1, "steps": [{"evidenceId": "step-evidence-1"}]},
            "execution": {"status": "FAILED"},
            "failureEvidence": [{"evidenceId": "attempt-evidence-1", "errorCode": "APPROVER_NOT_FOUND"}],
        },
    }


def client(response: str) -> TestClient:
    return TestClient(
        create_app(
            settings=Settings(
                _env_file=None,
                app_env="test",
                gemini_api_key="gemini-test-not-a-real-key",
                ai_service_shared_secret=SERVICE_SECRET,
            ),
            provider=FakeFailureProvider(response),
        )
    )


def test_failure_route_requires_internal_service_authentication() -> None:
    with client(explanation_response()) as test_client:
        response = test_client.post("/internal/v1/workflows/failure-explanation", json=request_body())

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_failure_route_returns_structured_data_and_preserves_correlation_id() -> None:
    with client(explanation_response()) as test_client:
        response = test_client.post(
            "/internal/v1/workflows/failure-explanation",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}", "X-Correlation-ID": CORRELATION_ID},
            json=request_body(),
        )

    assert response.status_code == 200
    assert response.headers["x-correlation-id"] == CORRELATION_ID
    assert response.json()["referencedEvidenceIds"] == ["attempt-evidence-1"]
    assert set(response.json()) == {
        "explanation", "confirmedFacts", "possibleCauses", "correctiveSuggestions",
        "referencedEvidenceIds", "limitations",
    }


def test_failure_route_returns_sanitized_validation_error() -> None:
    invalid = request_body()
    invalid["question"] = " "
    with client(explanation_response()) as test_client:
        response = test_client.post(
            "/internal/v1/workflows/failure-explanation",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=invalid,
        )

    assert response.status_code == 400
    assert response.json()["code"] == "VALIDATION_ERROR"
    assert "failureContext" not in response.text or "invalid" in response.text.lower()


def test_failure_route_is_unavailable_without_gemini_structured_provider() -> None:
    settings = Settings(
        _env_file=None,
        ai_provider="openai",
        openai_api_key="sk-test-not-a-real-key",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    with TestClient(create_app(settings=settings, provider=FakeFailureProvider(explanation_response()))) as test_client:
        response = test_client.post(
            "/internal/v1/workflows/failure-explanation",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=request_body(),
        )

    assert response.status_code == 503
    assert response.json()["code"] == "SERVICE_NOT_READY"
