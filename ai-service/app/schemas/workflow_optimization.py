import json
from typing import Any

from pydantic import BaseModel, ConfigDict, Field, StrictStr, field_validator, model_validator

MAX_OPTIMIZATION_QUESTION_LENGTH = 2_000
MAX_ANALYTICS_CONTEXT_BYTES = 32_768
MAX_OPTIMIZATION_RESPONSE_BYTES = 16_384

WORKFLOW_OPTIMIZATION_RESPONSE_SCHEMA: dict[str, Any] = {
    "type": "OBJECT",
    "properties": {
        "summary": {"type": "STRING"},
        "bottlenecks": {
            "type": "ARRAY",
            "items": {"type": "OBJECT", "properties": {
                "observation": {"type": "STRING"}, "metricRefs": {"type": "ARRAY", "items": {"type": "STRING"}},
            }, "required": ["observation", "metricRefs"]},
        },
        "hypotheses": {
            "type": "ARRAY",
            "items": {"type": "OBJECT", "properties": {
                "hypothesis": {"type": "STRING"}, "metricRefs": {"type": "ARRAY", "items": {"type": "STRING"}},
            }, "required": ["hypothesis", "metricRefs"]},
        },
        "recommendations": {
            "type": "ARRAY",
            "items": {"type": "OBJECT", "properties": {
                "suggestion": {"type": "STRING"}, "metricRefs": {"type": "ARRAY", "items": {"type": "STRING"}},
                "limitations": {"type": "ARRAY", "items": {"type": "STRING"}},
            }, "required": ["suggestion", "metricRefs", "limitations"]},
        },
        "limitations": {"type": "ARRAY", "items": {"type": "STRING"}},
    },
    "required": ["summary", "bottlenecks", "hypotheses", "recommendations", "limitations"],
}


class WorkflowOptimizationRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    question: StrictStr = Field(min_length=1, max_length=MAX_OPTIMIZATION_QUESTION_LENGTH)
    analytics_context: dict[str, Any] = Field(alias="analyticsContext")

    @field_validator("question")
    @classmethod
    def question_must_contain_text(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("must not be blank")
        return normalized

    @model_validator(mode="after")
    def context_must_fit_limit(self) -> "WorkflowOptimizationRequest":
        try:
            context_bytes = json.dumps(
                self.analytics_context,
                ensure_ascii=False,
                allow_nan=False,
                separators=(",", ":"),
            ).encode("utf-8")
        except (TypeError, ValueError, UnicodeEncodeError) as exc:
            raise ValueError("analytics context must be valid JSON data") from exc
        if len(context_bytes) > MAX_ANALYTICS_CONTEXT_BYTES:
            raise ValueError("analytics context exceeds the allowed size")
        return self


class OptimizationBottleneck(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    observation: StrictStr = Field(min_length=1, max_length=1_000)
    metric_refs: list[StrictStr] = Field(alias="metricRefs", max_length=50)


class OptimizationHypothesis(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    hypothesis: StrictStr = Field(min_length=1, max_length=1_000)
    metric_refs: list[StrictStr] = Field(alias="metricRefs", max_length=50)


class OptimizationRecommendation(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    suggestion: StrictStr = Field(min_length=1, max_length=1_000)
    metric_refs: list[StrictStr] = Field(alias="metricRefs", max_length=50)
    limitations: list[StrictStr] = Field(max_length=6)


class WorkflowOptimizationResponse(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    summary: StrictStr = Field(min_length=1, max_length=4_000)
    bottlenecks: list[OptimizationBottleneck] = Field(max_length=8)
    hypotheses: list[OptimizationHypothesis] = Field(max_length=8)
    recommendations: list[OptimizationRecommendation] = Field(max_length=8)
    limitations: list[StrictStr] = Field(max_length=8)

    @field_validator("summary")
    @classmethod
    def summary_must_contain_text(cls, value: str) -> str:
        normalized = value.strip()
        if not normalized:
            raise ValueError("must not be blank")
        return normalized

    @field_validator("limitations")
    @classmethod
    def limitations_must_contain_text(cls, values: list[str]) -> list[str]:
        normalized = [value.strip() for value in values]
        if any(not value or len(value) > 800 for value in normalized):
            raise ValueError("limitations must contain bounded text")
        return normalized

    @model_validator(mode="after")
    def references_must_be_unique(self) -> "WorkflowOptimizationResponse":
        for item in [*self.bottlenecks, *self.hypotheses, *self.recommendations]:
            if len(set(item.metric_refs)) != len(item.metric_refs):
                raise ValueError("metric references must be unique")
        return self
