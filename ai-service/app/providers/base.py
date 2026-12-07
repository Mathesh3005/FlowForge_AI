from typing import Protocol


class LLMProvider(Protocol):
    async def generate_text(
        self,
        *,
        prompt: str,
        system_prompt: str | None = None,
    ) -> str: ...