from typing import Any

from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import SERVICE_SECRET

CORRELATION_ID = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9"


class FakeOptimizationProvider:
    def __init__(self) -> None:
        self.response = '{"summary":"Use observed metrics to review the step.","bottlenecks":[],"hypotheses":[],"recommendations":[],"limitations":[]}'

    async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
        return "unused"

    async def generate_structured_json(self, **_: Any) -> str:
        return self.response


def request_body() -> dict[str, Any]:
    return {
        "question": "How can this workflow improve?",
        "analyticsContext": {"analytics": {"sampleCounts": {"totalExecutions": 3},
                                             "workflowDuration": {"averageMetricId": "workflow.duration.average",
                                                                  "averageMs": 1200}}},
    }


def client() -> TestClient:
    return TestClient(create_app(
        settings=Settings(_env_file=None, app_env="test", gemini_api_key="gemini-test-not-a-real-key",
                          ai_service_shared_secret=SERVICE_SECRET),
        provider=FakeOptimizationProvider(),
    ))


def test_optimization_route_requires_internal_service_authentication() -> None:
    with client() as test_client:
        response = test_client.post("/internal/v1/workflows/optimization", json=request_body())

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_optimization_route_returns_structured_data_and_preserves_correlation_id() -> None:
    with client() as test_client:
        response = test_client.post(
            "/internal/v1/workflows/optimization",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}", "X-Correlation-ID": CORRELATION_ID},
            json=request_body(),
        )

    assert response.status_code == 200
    assert response.headers["x-correlation-id"] == CORRELATION_ID
    assert response.json()["summary"] == "Use observed metrics to review the step."
    assert set(response.json()) == {"summary", "bottlenecks", "hypotheses", "recommendations", "limitations"}


def test_optimization_route_rejects_invalid_input_with_sanitized_error() -> None:
    invalid = request_body()
    invalid["question"] = " "
    with client() as test_client:
        response = test_client.post(
            "/internal/v1/workflows/optimization",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=invalid,
        )

    assert response.status_code == 400
    assert response.json()["code"] == "VALIDATION_ERROR"
    assert "analyticsContext" not in response.text


def test_optimization_route_requires_gemini_structured_provider() -> None:
    settings = Settings(_env_file=None, ai_provider="openai", openai_api_key="sk-test-not-a-real-key",
                        gemini_api_key="gemini-test-not-a-real-key", ai_service_shared_secret=SERVICE_SECRET)
    with TestClient(create_app(settings=settings, provider=FakeOptimizationProvider())) as test_client:
        response = test_client.post(
            "/internal/v1/workflows/optimization",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json=request_body(),
        )

    assert response.status_code == 503
    assert response.json()["code"] == "SERVICE_NOT_READY"
