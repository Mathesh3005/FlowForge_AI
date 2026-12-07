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
    if settings.readiness_errors() or provider is None:
        return JSONResponse(status_code=503, content={"status": "not_ready"})
    return {"status": "ok"}