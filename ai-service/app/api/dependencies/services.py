from fastapi import Request

from app.core.exceptions import ServiceNotReadyError
from app.services.text_generation import TextGenerationService
from app.services.workflow_generation import WorkflowGenerationService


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