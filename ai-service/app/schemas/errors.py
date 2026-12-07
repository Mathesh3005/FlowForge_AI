from pydantic import BaseModel, ConfigDict, Field


class FieldError(BaseModel):
    field: str
    code: str
    message: str


class ProblemDetails(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    type: str
    title: str
    status: int
    code: str
    detail: str
    instance: str
    correlation_id: str = Field(alias="correlationId")
    field_errors: list[FieldError] | None = Field(default=None, alias="fieldErrors")

    def model_dump_for_api(self) -> dict[str, object]:
        return self.model_dump(by_alias=True, exclude_none=True)