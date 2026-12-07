import re
from typing import Any, Literal

from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    StrictBool,
    StrictFloat,
    StrictInt,
    StrictStr,
    ValidationInfo,
    field_validator,
    model_validator,
)

_INPUT_KEY_PATTERN = re.compile(r"^[A-Za-z][A-Za-z0-9_]{0,99}$")
_CONDITION_PATH_PATTERN = re.compile(
    r"^[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)*$"
)
_SCALAR_VALUE = StrictStr | StrictInt | StrictFloat | StrictBool | None

WORKFLOW_DEFINITION_RESPONSE_SCHEMA: dict[str, Any] = {
    "type": "OBJECT",
    "properties": {
        "triggerType": {"type": "STRING", "enum": ["MANUAL"]},
        "inputSchema": {"type": "OBJECT"},
        "definitionMetadata": {"type": "OBJECT"},
        "steps": {
            "type": "ARRAY",
            "items": {
                "type": "OBJECT",
                "properties": {
                    "stepKey": {"type": "STRING"},
                    "name": {"type": "STRING"},
                    "type": {
                        "type": "STRING",
                        "enum": ["START", "TASK", "CONDITION", "APPROVAL", "END"],
                    },
                    "configuration": {"type": "OBJECT"},
                    "positionX": {"type": "NUMBER", "nullable": True},
                    "positionY": {"type": "NUMBER", "nullable": True},
                },
                "required": ["stepKey", "name", "type", "configuration"],
            },
        },
        "transitions": {
            "type": "ARRAY",
            "items": {
                "type": "OBJECT",
                "properties": {
                    "sourceStepKey": {"type": "STRING"},
                    "targetStepKey": {"type": "STRING"},
                    "condition": {"type": "OBJECT", "nullable": True},
                    "priority": {"type": "INTEGER"},
                },
                "required": ["sourceStepKey", "targetStepKey", "priority"],
            },
        },
    },
    "required": [
        "triggerType",
        "inputSchema",
        "definitionMetadata",
        "steps",
        "transitions",
    ],
}


class WorkflowGenerationRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    prompt: str = Field(min_length=1, max_length=20_000)
    approval_role_code: str | None = Field(
        default=None,
        alias="approvalRoleCode",
        min_length=1,
        max_length=100,
    )

    @field_validator("prompt")
    @classmethod
    def prompt_must_contain_text(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("must not be blank")
        return value.strip()

    @field_validator("approval_role_code")
    @classmethod
    def role_code_must_contain_text(cls, value: str | None) -> str | None:
        if value is not None and not value.strip():
            raise ValueError("must not be blank")
        return value


class WorkflowInputProperty(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    type: Literal["string", "number", "integer", "boolean"]


class WorkflowInputSchema(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    type: Literal["object"]
    properties: dict[str, WorkflowInputProperty] = Field(default_factory=dict)
    required: list[str] = Field(default_factory=list)
    additional_properties: StrictBool = Field(default=True, alias="additionalProperties")

    @model_validator(mode="after")
    def validate_property_contract(self) -> "WorkflowInputSchema":
        if any(not _INPUT_KEY_PATTERN.fullmatch(key) for key in self.properties):
            raise ValueError("input property names are unsupported")
        if len(set(self.required)) != len(self.required):
            raise ValueError("required input properties must be unique")
        if any(key not in self.properties for key in self.required):
            raise ValueError("required input properties must be declared")
        return self


class WorkflowCondition(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    path: str = Field(min_length=1, max_length=200)
    operator: Literal[
        "EQUALS",
        "NOT_EQUALS",
        "GREATER_THAN",
        "GREATER_THAN_OR_EQUAL",
        "LESS_THAN",
        "LESS_THAN_OR_EQUAL",
        "CONTAINS",
        "EXISTS",
    ]
    value: _SCALAR_VALUE = None

    @field_validator("path")
    @classmethod
    def path_must_be_supported(cls, value: str) -> str:
        if not _CONDITION_PATH_PATTERN.fullmatch(value):
            raise ValueError("condition path is unsupported")
        return value

    @model_validator(mode="after")
    def validate_value_for_operator(self) -> "WorkflowCondition":
        has_value = "value" in self.model_fields_set
        if self.operator == "EXISTS":
            if has_value:
                raise ValueError("EXISTS conditions must not include a value")
        elif not has_value or self.value is None:
            raise ValueError("this condition operator requires a scalar value")
        return self


class WorkflowStepCandidate(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    step_key: str = Field(alias="stepKey", min_length=1, max_length=100)
    name: str = Field(min_length=1, max_length=160)
    type: Literal["START", "TASK", "CONDITION", "APPROVAL", "END"]
    configuration: dict[str, Any]
    position_x: StrictInt | StrictFloat | None = Field(default=None, alias="positionX")
    position_y: StrictInt | StrictFloat | None = Field(default=None, alias="positionY")

    @field_validator("step_key", "name")
    @classmethod
    def text_must_not_be_blank(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("must not be blank")
        return value

    @model_validator(mode="after")
    def validate_configuration(self, info: ValidationInfo) -> "WorkflowStepCandidate":
        config = self.configuration
        if self.type in {"START", "CONDITION", "END"}:
            if config:
                raise ValueError("this node type does not accept configuration")
        elif self.type == "TASK":
            if set(config) != {"key", "value"}:
                raise ValueError("TASK configuration must set one scalar context value")
            key = config.get("key")
            value = config.get("value")
            if not isinstance(key, str) or not _INPUT_KEY_PATTERN.fullmatch(key):
                raise ValueError("TASK context key is unsupported")
            if value is not None and not isinstance(value, (str, bool, int, float)):
                raise ValueError("TASK value must be a scalar")
        else:
            if set(config) - {"assigneeStrategy", "roleCode", "selfApprovalAllowed"}:
                raise ValueError("APPROVAL configuration contains unsupported fields")
            strategy = config.get("assigneeStrategy")
            if strategy == "REQUESTER_MANAGER":
                if "roleCode" in config:
                    raise ValueError("REQUESTER_MANAGER must not include a role code")
            elif strategy == "ROLE":
                role_code = config.get("roleCode")
                if not isinstance(role_code, str) or not role_code.strip():
                    raise ValueError("ROLE approval requires an authorized role code")
                authorized_role_code = (info.context or {}).get("approval_role_code")
                if authorized_role_code is None or role_code != authorized_role_code:
                    raise ValueError("ROLE approval does not match the authorized role")
            else:
                raise ValueError("APPROVAL assignee strategy is unsupported")
            if "selfApprovalAllowed" in config and not isinstance(
                config["selfApprovalAllowed"], bool
            ):
                raise ValueError("selfApprovalAllowed must be a boolean")
        return self


class WorkflowTransitionCandidate(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    source_step_key: str = Field(alias="sourceStepKey", min_length=1, max_length=100)
    target_step_key: str = Field(alias="targetStepKey", min_length=1, max_length=100)
    condition: WorkflowCondition | None = None
    priority: StrictInt

    @field_validator("source_step_key", "target_step_key")
    @classmethod
    def step_reference_must_not_be_blank(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("must not be blank")
        return value


class WorkflowDefinitionCandidate(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, populate_by_name=True)

    trigger_type: Literal["MANUAL"] = Field(alias="triggerType")
    input_schema: WorkflowInputSchema = Field(alias="inputSchema")
    definition_metadata: dict[str, Any] = Field(alias="definitionMetadata")
    steps: list[WorkflowStepCandidate] = Field(max_length=500)
    transitions: list[WorkflowTransitionCandidate] = Field(max_length=1_000)

    @field_validator("definition_metadata")
    @classmethod
    def metadata_must_be_empty(cls, value: dict[str, Any]) -> dict[str, Any]:
        if value:
            raise ValueError("definitionMetadata must be empty")
        return value

    @model_validator(mode="after")
    def validate_references_and_routes(self) -> "WorkflowDefinitionCandidate":
        steps_by_key = {step.step_key: step for step in self.steps}
        if len(steps_by_key) != len(self.steps):
            raise ValueError("step keys must be unique")

        priorities: set[tuple[str, int]] = set()
        routes: set[tuple[str, str, str | None]] = set()
        for transition in self.transitions:
            source = steps_by_key.get(transition.source_step_key)
            if source is None or transition.target_step_key not in steps_by_key:
                raise ValueError("transition references an unknown step")
            if transition.source_step_key == transition.target_step_key:
                raise ValueError("self transitions are unsupported")
            if transition.condition is not None and source.type != "CONDITION":
                raise ValueError("conditional routes must originate at CONDITION nodes")
            priority_key = (transition.source_step_key, transition.priority)
            if priority_key in priorities:
                raise ValueError("transition priorities must be unique per source")
            priorities.add(priority_key)
            condition_key = (
                transition.condition.model_dump_json()
                if transition.condition is not None
                else None
            )
            route_key = (
                transition.source_step_key,
                transition.target_step_key,
                condition_key,
            )
            if route_key in routes:
                raise ValueError("duplicate transitions are unsupported")
            routes.add(route_key)
        return self
