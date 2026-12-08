import json
from typing import Any

from pydantic import BaseModel, ConfigDict, Field, StrictStr, field_validator, model_validator

MAX_FAILURE_QUESTION_LENGTH = 4_000
MAX_FAILURE_CONTEXT_BYTES = 32_768
MAX_FAILURE_RESPONSE_BYTES = 16_384

WORKFLOW_FAILURE_EXPLANATION_RESPONSE_SCHEMA: dict[str, Any] = {
    "type": "OBJECT",
    "properties": {
        "explanation": {"type": "STRING"},
        "confirmedFacts": {"type": "ARRAY", "items": {"type": "STRING"}},
        "possibleCauses": {"type": "ARRAY", "items": {"type": "STRING"}},
        "correctiveSuggestions": {"type": "ARRAY", "items": {"type": "STRING"}},
        "referencedEvidenceIds": {"type": "ARRAY", "items": {"type": "STRING"}},
        "limitations": {"type": "ARRAY", "items": {"type": "STRING"}},
    },
    "required": [
        "explanation",
        "confirmedFacts",
        "possibleCauses",
        "correctiveSuggestions",
        "referencedEvidenceIds",
        "limitations",
    ],
}


class WorkflowFailureExplanationRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    question: StrictStr = Field(min_length=1, max_length=MAX_FAILURE_QUESTION_LENGTH)
    failure_context: dict[str, Any] = Field(alias="failureContext")

    @field_validator("question")
    @classmethod
    def question_must_contain_text(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("must not be blank")
        return normalized

    @model_validator(mode="after")
    def context_must_fit_limit(self) -> "WorkflowFailureExplanationRequest":
        try:
            context_bytes = json.dumps(
                self.failure_context,
                ensure_ascii=False,
                allow_nan=False,
                separators=(",", ":"),
            ).encode("utf-8")
        except (TypeError, ValueError, UnicodeEncodeError) as exc:
            raise ValueError("failure context must be valid JSON data") from exc
        if len(context_bytes) > MAX_FAILURE_CONTEXT_BYTES:
            raise ValueError("failure context exceeds the allowed size")
        return self


class WorkflowFailureExplanationResponse(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    explanation: StrictStr = Field(min_length=1, max_length=4_000)
    confirmed_facts: list[StrictStr] = Field(alias="confirmedFacts", max_length=8)
    possible_causes: list[StrictStr] = Field(alias="possibleCauses", max_length=8)
    corrective_suggestions: list[StrictStr] = Field(alias="correctiveSuggestions", max_length=8)
    referenced_evidence_ids: list[StrictStr] = Field(alias="referencedEvidenceIds", max_length=100)
    limitations: list[StrictStr] = Field(max_length=8)

    @field_validator("explanation")
    @classmethod
    def explanation_must_contain_text(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("must not be blank")
        return normalized

    @field_validator(
        "confirmed_facts",
        "possible_causes",
        "corrective_suggestions",
        "referenced_evidence_ids",
        "limitations",
    )
    @classmethod
    def list_items_must_contain_text(cls, values: list[str]) -> list[str]:
        normalized = [value.strip() for value in values]
        if any(not value for value in normalized):
            raise ValueError("items must not be blank")
        return normalized

    @model_validator(mode="after")
    def evidence_references_must_be_unique(self) -> "WorkflowFailureExplanationResponse":
        if len(set(self.referenced_evidence_ids)) != len(self.referenced_evidence_ids):
            raise ValueError("evidence references must be unique")
        return self
