from fastapi import APIRouter, Depends

from app.api.dependencies.auth import require_service_auth
from app.api.dependencies.services import (
    get_text_generation_service,
    get_workflow_assistant_service,
    get_workflow_failure_explanation_service,
    get_workflow_generation_service,
    get_workflow_optimization_service,
)
from app.schemas.workflow_assistant import WorkflowAssistantRequest, WorkflowAssistantResponse
from app.schemas.workflow_failure_explanation import (
    WorkflowFailureExplanationRequest,
    WorkflowFailureExplanationResponse,
)
from app.schemas.workflow_optimization import WorkflowOptimizationRequest, WorkflowOptimizationResponse
from app.schemas.text_generation import TextGenerationRequest, TextGenerationResponse
from app.schemas.workflow_generation import (
    WorkflowDefinitionCandidate,
    WorkflowGenerationRequest,
)
from app.services.text_generation import TextGenerationService
from app.services.workflow_assistant import WorkflowAssistantService
from app.services.workflow_failure_explanation import WorkflowFailureExplanationService
from app.services.workflow_generation import WorkflowGenerationService
from app.services.workflow_optimization import WorkflowOptimizationService

router = APIRouter(
    prefix="/internal/v1",
    tags=["internal"],
    dependencies=[Depends(require_service_auth)],
)


@router.post("/text/generate", response_model=TextGenerationResponse)
async def generate_text(
    request: TextGenerationRequest,
    service: TextGenerationService = Depends(get_text_generation_service),
) -> TextGenerationResponse:
    text = await service.generate_text(
        prompt=request.prompt,
        system_prompt=request.system_prompt,
    )
    return TextGenerationResponse(text=text, model=service.model)


@router.post(
    "/workflows/generate",
    response_model=WorkflowDefinitionCandidate,
    response_model_exclude_unset=True,
)
async def generate_workflow(
    request: WorkflowGenerationRequest,
    service: WorkflowGenerationService = Depends(get_workflow_generation_service),
) -> WorkflowDefinitionCandidate:
    return await service.generate(request)


@router.post("/workflows/assistant", response_model=WorkflowAssistantResponse)
async def answer_workflow_question(
    request: WorkflowAssistantRequest,
    service: WorkflowAssistantService = Depends(get_workflow_assistant_service),
) -> WorkflowAssistantResponse:
    return await service.answer(request)


@router.post(
    "/workflows/failure-explanation",
    response_model=WorkflowFailureExplanationResponse,
)
async def explain_workflow_failure(
    request: WorkflowFailureExplanationRequest,
    service: WorkflowFailureExplanationService = Depends(get_workflow_failure_explanation_service),
) -> WorkflowFailureExplanationResponse:
    return await service.explain(request)


@router.post("/workflows/optimization", response_model=WorkflowOptimizationResponse)
async def optimize_workflow(
    request: WorkflowOptimizationRequest,
    service: WorkflowOptimizationService = Depends(get_workflow_optimization_service),
) -> WorkflowOptimizationResponse:
    return await service.analyze(request)