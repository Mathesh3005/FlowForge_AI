import json
from typing import Any

from pydantic import BaseModel, ConfigDict, Field, StrictStr, field_validator, model_validator

MAX_ASSISTANT_QUESTION_LENGTH = 4_000
MAX_WORKFLOW_CONTEXT_BYTES = 32_768
MAX_ASSISTANT_RESPONSE_BYTES = 16_384

WORKFLOW_ASSISTANT_RESPONSE_SCHEMA: dict[str, Any] = {
    "type": "OBJECT",
    "properties": {
        "answer": {"type": "STRING"},
        "keyPoints": {"type": "ARRAY", "items": {"type": "STRING"}},
        "referencedStepKeys": {"type": "ARRAY", "items": {"type": "STRING"}},
        "limitations": {"type": "ARRAY", "items": {"type": "STRING"}},
    },
    "required": ["answer", "keyPoints", "referencedStepKeys", "limitations"],
}


class WorkflowAssistantRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    question: StrictStr = Field(min_length=1, max_length=MAX_ASSISTANT_QUESTION_LENGTH)
    workflow_context: dict[str, Any] = Field(alias="workflowContext")

    @field_validator("question")
    @classmethod
    def question_must_contain_text(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("must not be blank")
        return value.strip()

    @model_validator(mode="after")
    def context_must_fit_limit(self) -> "WorkflowAssistantRequest":
        try:
            context_bytes = json.dumps(
                self.workflow_context,
                ensure_ascii=False,
                allow_nan=False,
                separators=(",", ":"),
            ).encode("utf-8")
        except (TypeError, ValueError, UnicodeEncodeError) as exc:
            raise ValueError("workflow context must be valid JSON data") from exc
        if len(context_bytes) > MAX_WORKFLOW_CONTEXT_BYTES:
            raise ValueError("workflow context exceeds the allowed size")
        return self


class WorkflowAssistantResponse(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    answer: StrictStr = Field(min_length=1, max_length=4_000)
    key_points: list[StrictStr] = Field(alias="keyPoints", max_length=8)
    referenced_step_keys: list[StrictStr] = Field(alias="referencedStepKeys", max_length=100)
    limitations: list[StrictStr] = Field(max_length=8)

    @field_validator("answer")
    @classmethod
    def answer_must_contain_text(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("must not be blank")
        return normalized

    @field_validator("key_points", "referenced_step_keys", "limitations")
    @classmethod
    def list_items_must_contain_text(cls, values: list[str]) -> list[str]:
        normalized = [value.strip() for value in values]
        if any(not value for value in normalized):
            raise ValueError("items must not be blank")
        return normalized

    @model_validator(mode="after")
    def references_must_be_unique(self) -> "WorkflowAssistantResponse":
        if len(set(self.referenced_step_keys)) != len(self.referenced_step_keys):
            raise ValueError("referenced step keys must be unique")
        return self
