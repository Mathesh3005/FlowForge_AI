import json
from typing import Any


class DevelopmentMockProvider:
    async def generate_text(
        self,
        *,
        prompt: str,
        system_prompt: str | None = None,
    ) -> str:
        return "Local mock response. No external AI provider was contacted."

    async def generate_structured_json(
        self,
        *,
        prompt: str,
        system_prompt: str,
        response_schema: dict[str, Any],
    ) -> str:
        properties = response_schema.get("properties", {})
        if "answer" in properties:
            response = {
                "answer": "This is a deterministic response from the local development mock.",
                "keyPoints": ["No external AI provider was contacted."],
                "referencedStepKeys": [],
                "limitations": ["The local mock does not analyze workflow context."],
            }
        elif "explanation" in properties:
            response = {
                "explanation": "The local mock does not analyze real workflow failure evidence.",
                "confirmedFacts": [],
                "possibleCauses": [],
                "correctiveSuggestions": [],
                "referencedEvidenceIds": [],
                "limitations": ["No external AI provider was contacted."],
            }
        elif "recommendations" in properties and "summary" in properties:
            response = {
                "summary": "The local mock does not analyze workflow performance metrics.",
                "bottlenecks": [],
                "hypotheses": [],
                "recommendations": [],
                "limitations": ["No external AI provider was contacted."],
            }
        elif "triggerType" in properties:
            response = {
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
        else:
            raise ValueError("Unsupported development mock response schema.")
        return json.dumps(response)