from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

router = APIRouter(prefix="/health", tags=["health"])


@router.get("/live")
async def live() -> dict[str, str]:
    return {"status": "ok"}


@router.get("/ready", response_model=None)
async def ready(request: Request) -> dict[str, str] | JSONResponse:
    settings = request.app.state.settings
    provider = request.app.state.provider
    required_workflow_services = (
        request.app.state.workflow_generation_service,
        request.app.state.workflow_assistant_service,
        request.app.state.workflow_failure_explanation_service,
        request.app.state.workflow_optimization_service,
    )
    if settings.readiness_errors() or provider is None or any(
        service is None for service in required_workflow_services
    ):
        return JSONResponse(status_code=503, content={"status": "not_ready"})
    return {"status": "ok"}