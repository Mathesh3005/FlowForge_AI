import asyncio
import json
from typing import Any

import pytest

from app.core.exceptions import ProviderInvalidResponseError
from app.schemas.workflow_generation import WorkflowGenerationRequest
from app.services.workflow_generation import WorkflowGenerationService


def valid_definition() -> dict[str, Any]:
    return {
        "triggerType": "MANUAL",
        "inputSchema": {
            "type": "object",
            "properties": {"amount": {"type": "number"}},
            "required": ["amount"],
            "additionalProperties": False,
        },
        "definitionMetadata": {},
        "steps": [
            {"stepKey": "start", "name": "Start", "type": "START", "configuration": {}},
            {
                "stepKey": "set_status",
                "name": "Set status",
                "type": "TASK",
                "configuration": {"key": "status", "value": "pending"},
            },
            {"stepKey": "end", "name": "End", "type": "END", "configuration": {}},
        ],
        "transitions": [
            {"sourceStepKey": "start", "targetStepKey": "set_status", "condition": None, "priority": 0},
            {"sourceStepKey": "set_status", "targetStepKey": "end", "condition": None, "priority": 0},
        ],
    }


class FakeStructuredProvider:
    def __init__(self, response: str) -> None:
        self.response = response
        self.call: dict[str, Any] | None = None

    async def generate_structured_json(self, **kwargs: Any) -> str:
        self.call = kwargs
        return self.response


def request(role_code: str | None = None) -> WorkflowGenerationRequest:
    return WorkflowGenerationRequest(prompt="Route a request for review", approvalRoleCode=role_code)


def test_generation_returns_definition_candidate_and_structured_contract() -> None:
    provider = FakeStructuredProvider(json.dumps(valid_definition()))
    service = WorkflowGenerationService(provider, "gemini-free-test")

    result = asyncio.run(service.generate(request()))

    assert result.model_dump(by_alias=True)["triggerType"] == "MANUAL"
    assert provider.call["response_schema"]["required"] == [
        "triggerType",
        "inputSchema",
        "definitionMetadata",
        "steps",
        "transitions",
    ]
    assert "untrusted user content" in provider.call["prompt"]
    assert "Do not generate ROLE approvals" in provider.call["system_prompt"]


def test_generation_allows_only_the_explicit_authorized_role_code() -> None:
    definition = valid_definition()
    definition["steps"].insert(
        2,
        {
            "stepKey": "approval",
            "name": "Approve",
            "type": "APPROVAL",
            "configuration": {"assigneeStrategy": "ROLE", "roleCode": "FINANCE_REVIEWER"},
        },
    )
    definition["transitions"] = [
        {"sourceStepKey": "start", "targetStepKey": "set_status", "condition": None, "priority": 0},
        {"sourceStepKey": "set_status", "targetStepKey": "approval", "condition": None, "priority": 0},
        {"sourceStepKey": "approval", "targetStepKey": "end", "condition": None, "priority": 0},
    ]
    provider = FakeStructuredProvider(json.dumps(definition))
    service = WorkflowGenerationService(provider, "gemini-free-test")

    result = asyncio.run(service.generate(request("FINANCE_REVIEWER")))

    assert result.steps[2].configuration["roleCode"] == "FINANCE_REVIEWER"
    assert '"FINANCE_REVIEWER"' in provider.call["system_prompt"]


@pytest.mark.parametrize(
    "response",
    [
        "not JSON",
        json.dumps({**valid_definition(), "untrustedExtra": True}),
        json.dumps({**valid_definition(), "triggerType": "SCHEDULED"}),
        json.dumps(
            {
                **valid_definition(),
                "steps": [
                    {"stepKey": "start", "name": "Start", "type": "SCRIPT", "configuration": {}}
                ],
            }
        ),
        json.dumps(
            {
                **valid_definition(),
                "steps": [
                    {"stepKey": "start", "name": "Start", "type": "START", "configuration": {"command": "run"}}
                ],
            }
        ),
        '{"triggerType":"MANUAL","triggerType":"MANUAL"}',
    ],
)
def test_generation_rejects_malformed_or_unsupported_candidate(response: str) -> None:
    service = WorkflowGenerationService(FakeStructuredProvider(response), "gemini-free-test")

    with pytest.raises(ProviderInvalidResponseError) as error_info:
        asyncio.run(service.generate(request()))

    assert error_info.value.status_code == 502
    assert response[:20] not in str(error_info.value)


def test_generation_rejects_role_approval_without_authorized_role() -> None:
    definition = valid_definition()
    definition["steps"].append(
        {
            "stepKey": "approval",
            "name": "Approve",
            "type": "APPROVAL",
            "configuration": {"assigneeStrategy": "ROLE", "roleCode": "INVENTED"},
        }
    )
    service = WorkflowGenerationService(FakeStructuredProvider(json.dumps(definition)), "gemini-free-test")

    with pytest.raises(ProviderInvalidResponseError):
        asyncio.run(service.generate(request()))


def test_generation_rejects_oversized_model_response() -> None:
    oversized = json.dumps(valid_definition()) + (" " * 262_145)
    service = WorkflowGenerationService(FakeStructuredProvider(oversized), "gemini-free-test")

    with pytest.raises(ProviderInvalidResponseError):
        asyncio.run(service.generate(request()))
