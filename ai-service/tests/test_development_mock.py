import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import SERVICE_SECRET


@pytest.fixture
def development_mock_client():
    settings = Settings(
        _env_file=None,
        app_env="development",
        ai_provider="mock",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    with TestClient(create_app(settings=settings)) as client:
        yield client


@pytest.mark.parametrize(
    ("path", "payload", "expected_fields"),
    [
        (
            "/internal/v1/workflows/generate",
            {"prompt": "Create a synthetic workflow"},
            {"triggerType", "inputSchema", "definitionMetadata", "steps", "transitions"},
        ),
        (
            "/internal/v1/workflows/assistant",
            {
                "question": "Summarize the workflow",
                "workflowContext": {"steps": [{"stepKey": "start", "type": "START"}]},
            },
            {"answer", "keyPoints", "referencedStepKeys", "limitations"},
        ),
        (
            "/internal/v1/workflows/failure-explanation",
            {
                "question": "Explain the failure",
                "failureContext": {"failureEvidence": [{"evidenceId": "e-1"}]},
            },
            {
                "explanation",
                "confirmedFacts",
                "possibleCauses",
                "correctiveSuggestions",
                "referencedEvidenceIds",
                "limitations",
            },
        ),
        (
            "/internal/v1/workflows/optimization",
            {
                "question": "Review the metrics",
                "analyticsContext": {
                    "analytics": {
                        "sampleCounts": {"totalExecutions": 3},
                        "workflowDuration": {"averageMetricId": "duration.average", "averageMs": 1200},
                    }
                },
            },
            {"summary", "bottlenecks", "hypotheses", "recommendations", "limitations"},
        ),
    ],
)
def test_development_mock_returns_valid_structured_feature_responses(
    development_mock_client: TestClient,
    path: str,
    payload: dict[str, object],
    expected_fields: set[str],
) -> None:
    correlation_id = "6b53d278-1ac1-4f4d-b132-0582fccd8cd9"
    response = development_mock_client.post(
        path,
        headers={
            "Authorization": f"Bearer {SERVICE_SECRET}",
            "X-Correlation-ID": correlation_id,
        },
        json=payload,
    )

    assert response.status_code == 200
    assert set(response.json()) == expected_fields
    assert response.headers["x-correlation-id"] == correlation_id


def test_development_mock_supports_text_generation(development_mock_client: TestClient) -> None:
    response = development_mock_client.post(
        "/internal/v1/text/generate",
        headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
        json={"prompt": "Return a synthetic response"},
    )

    assert response.status_code == 200
    assert response.json()["text"] == "Local mock response. No external AI provider was contacted."
    assert response.json()["model"] == "local-mock"
