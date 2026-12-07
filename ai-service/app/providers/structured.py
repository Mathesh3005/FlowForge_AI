from typing import Any, Protocol


class StructuredOutputProvider(Protocol):
    async def generate_structured_json(
        self,
        *,
        prompt: str,
        system_prompt: str,
        response_schema: dict[str, Any],
    ) -> str: ...
