import asyncio
import json
import os
from typing import Any

import uvicorn

from app.core.config import Settings
from app.core.exceptions import AIServiceError
from app.main import create_app


class IntegrationFakeProvider:
    async def generate_text(self, *, prompt: str, system_prompt: str | None = None) -> str:
        return "The workflow has been reviewed."

    async def generate_structured_json(
        self,
        *,
        prompt: str,
        system_prompt: str,
        response_schema: dict[str, Any],
    ) -> str:
        if "__E2E_TIMEOUT__" in prompt:
            await asyncio.sleep(3)
        if "__E2E_UNAVAILABLE__" in prompt:
            raise AIServiceError(
                status_code=503,
                code="PROVIDER_UNAVAILABLE",
                title="Service unavailable",
                detail="The configured provider is unavailable.",
            )
        if "__E2E_MALFORMED__" in prompt:
            return '{"triggerType":"INVALID","private":"MALFORMED_PROVIDER_PAYLOAD_SECRET"}'
        return json.dumps(
            {
                "triggerType": "MANUAL",
                "inputSchema": {"type": "object"},
                "definitionMetadata": {},
                "steps": [
                    {
                        "stepKey": "start",
                        "name": "Start",
                        "type": "START",
                        "configuration": {},
                    },
                    {
                        "stepKey": "task",
                        "name": "Set status",
                        "type": "TASK",
                        "configuration": {"key": "status", "value": "READY"},
                    },
                    {
                        "stepKey": "end",
                        "name": "End",
                        "type": "END",
                        "configuration": {},
                    },
                ],
                "transitions": [
                    {"sourceStepKey": "start", "targetStepKey": "task", "priority": 0},
                    {"sourceStepKey": "task", "targetStepKey": "end", "priority": 0},
                ],
            }
        )


def create_integration_app():
    settings = Settings(
        _env_file=None,
        app_env="test",
        ai_provider="gemini",
        gemini_api_key="test-only-not-a-real-provider-key",
        ai_service_shared_secret=os.environ["AI_SERVICE_SHARED_SECRET"],
        host="127.0.0.1",
        port=int(os.environ["PORT"]),
    )
    return create_app(settings=settings, provider=IntegrationFakeProvider())


app = create_integration_app()


if __name__ == "__main__":
    uvicorn.run(app, host="127.0.0.1", port=int(os.environ["PORT"]))