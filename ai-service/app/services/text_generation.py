from app.providers.base import LLMProvider


class TextGenerationService:
    def __init__(self, provider: LLMProvider, model: str) -> None:
        self._provider = provider
        self.model = model

    async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
        return await self._provider.generate_text(
            prompt=prompt,
            system_prompt=system_prompt,
        )