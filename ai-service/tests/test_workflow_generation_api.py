import json
import logging
from typing import Any

from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import SERVICE_SECRET
from tests.test_workflow_generation import valid_definition


class FakeWorkflowProvider:
    def __init__(self, response: str | None = None) -> None:
        self.response = response

    async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
        return "unused"

    async def generate_structured_json(self, **kwargs: Any) -> str:
        return self.response or json.dumps(valid_definition())


def workflow_client() -> TestClient:
    settings = Settings(
        _env_file=None,
        app_env="test",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    return TestClient(create_app(settings=settings, provider=FakeWorkflowProvider()))


def test_workflow_generation_route_requires_service_authentication() -> None:
    with workflow_client() as client:
        response = client.post(
            "/internal/v1/workflows/generate",
            json={"prompt": "Generate a simple request workflow"},
        )

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_workflow_generation_route_returns_definition_itself() -> None:
    with workflow_client() as client:
        response = client.post(
            "/internal/v1/workflows/generate",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json={"prompt": "Generate a simple request workflow"},
        )

    assert response.status_code == 200
    assert set(response.json()) == {
        "triggerType",
        "inputSchema",
        "definitionMetadata",
        "steps",
        "transitions",
    }
    assert response.json()["triggerType"] == "MANUAL"


def test_exists_condition_keeps_backend_exact_key_contract() -> None:
    definition = valid_definition()
    definition["steps"].insert(
        1,
        {"stepKey": "condition", "name": "Check amount", "type": "CONDITION", "configuration": {}},
    )
    definition["transitions"] = [
        {"sourceStepKey": "start", "targetStepKey": "condition", "condition": None, "priority": 0},
        {
            "sourceStepKey": "condition",
            "targetStepKey": "set_status",
            "condition": {"path": "amount", "operator": "EXISTS"},
            "priority": 0,
        },
        {"sourceStepKey": "set_status", "targetStepKey": "end", "condition": None, "priority": 0},
    ]
    settings = Settings(
        _env_file=None,
        app_env="test",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    with TestClient(
        create_app(
            settings=settings,
            provider=FakeWorkflowProvider(json.dumps(definition)),
        )
    ) as client:
        response = client.post(
            "/internal/v1/workflows/generate",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json={"prompt": "Check if amount exists"},
        )

    assert response.status_code == 200
    assert set(response.json()["transitions"][1]["condition"]) == {"path", "operator"}


def test_workflow_generation_rejects_unknown_request_fields() -> None:
    with workflow_client() as client:
        response = client.post(
            "/internal/v1/workflows/generate",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json={"prompt": "Build a workflow", "tenantId": "not-accepted"},
        )

    assert response.status_code == 400
    assert response.json()["code"] == "VALIDATION_ERROR"


def test_workflow_generation_is_unavailable_for_non_gemini_provider() -> None:
    settings = Settings(
        _env_file=None,
        ai_provider="openai",
        openai_api_key="sk-test-not-a-real-key",
        gemini_api_key="gemini-test-not-a-real-key",
        ai_service_shared_secret=SERVICE_SECRET,
    )
    with TestClient(create_app(settings=settings, provider=FakeWorkflowProvider())) as client:
        response = client.post(
            "/internal/v1/workflows/generate",
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json={"prompt": "Build a workflow"},
        )

    assert response.status_code == 503
    assert response.json()["code"] == "SERVICE_NOT_READY"


def test_invalid_generated_output_is_not_exposed_or_logged(caplog) -> None:
    private_prompt = "private workflow requirement - do not disclose"
    private_output = "unparseable model response containing fake-api-key"
    logger = logging.getLogger("flowforge.ai")
    caplog.set_level(logging.INFO, logger="flowforge.ai")
    with TestClient(
        create_app(
            settings=Settings(
                _env_file=None,
                app_env="test",
                gemini_api_key="fake-api-key-not-a-real-secret",
                ai_service_shared_secret=SERVICE_SECRET,
            ),
            provider=FakeWorkflowProvider(private_output),
        )
    ) as client:
        response = client.post(
            "/internal/v1/workflows/generate",
            headers={
                "Authorization": f"Bearer {SERVICE_SECRET}",
                "X-Correlation-ID": "6b53d278-1ac1-4f4d-b132-0582fccd8cd9",
            },
            json={"prompt": private_prompt},
        )

    assert response.status_code == 502
    assert response.json()["code"] == "PROVIDER_INVALID_RESPONSE"
    assert response.headers["x-correlation-id"] == "6b53d278-1ac1-4f4d-b132-0582fccd8cd9"
    for sensitive_value in (private_prompt, private_output, "fake-api-key", SERVICE_SECRET):
        assert sensitive_value not in response.text
        assert sensitive_value not in caplog.text
