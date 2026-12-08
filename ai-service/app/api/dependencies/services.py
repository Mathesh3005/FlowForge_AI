from fastapi import Request

from app.core.exceptions import ServiceNotReadyError
from app.services.text_generation import TextGenerationService
from app.services.workflow_assistant import WorkflowAssistantService
from app.services.workflow_failure_explanation import WorkflowFailureExplanationService
from app.services.workflow_generation import WorkflowGenerationService
from app.services.workflow_optimization import WorkflowOptimizationService


def get_text_generation_service(request: Request) -> TextGenerationService:
    service = request.app.state.text_generation_service
    if service is None:
        raise ServiceNotReadyError()
    return service


def get_workflow_generation_service(request: Request) -> WorkflowGenerationService:
    service = request.app.state.workflow_generation_service
    if service is None:
        raise ServiceNotReadyError()
    return service


def get_workflow_assistant_service(request: Request) -> WorkflowAssistantService:
    service = request.app.state.workflow_assistant_service
    if service is None:
        raise ServiceNotReadyError()
    return service


def get_workflow_failure_explanation_service(request: Request) -> WorkflowFailureExplanationService:
    service = request.app.state.workflow_failure_explanation_service
    if service is None:
        raise ServiceNotReadyError()
    return service


def get_workflow_optimization_service(request: Request) -> WorkflowOptimizationService:
    service = request.app.state.workflow_optimization_service
    if service is None:
        raise ServiceNotReadyError()
    return service