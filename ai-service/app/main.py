import logging
import time
import uuid
from contextlib import asynccontextmanager
from typing import Any, cast

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.requests import Request as StarletteRequest
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from app.api.routes.health import router as health_router
from app.api.routes.internal import router as internal_router
from app.core.config import Settings, get_settings
from app.core.exceptions import AIServiceError
from app.core.logging import configure_logging
from app.providers.base import LLMProvider
from app.providers.gemini_provider import GeminiProvider
from app.providers.structured import StructuredOutputProvider
from app.schemas.errors import FieldError, ProblemDetails
from app.services.text_generation import TextGenerationService
from app.services.workflow_assistant import WorkflowAssistantService
from app.services.workflow_failure_explanation import WorkflowFailureExplanationService
from app.services.workflow_generation import WorkflowGenerationService
from app.services.workflow_optimization import WorkflowOptimizationService

_logger = logging.getLogger("flowforge.ai")


class RequestBodySizeLimitMiddleware:
    _HEALTH_PATHS = {"/health/live", "/health/ready"}

    def __init__(self, app: ASGIApp, *, max_body_size_bytes: int) -> None:
        self.app = app
        self.max_body_size_bytes = max_body_size_bytes

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or (
            scope.get("method") == "GET" and scope.get("path") in self._HEALTH_PATHS
        ):
            await self.app(scope, receive, send)
            return

        declared_length = self._declared_content_length(scope)
        request = StarletteRequest(scope, receive=receive)
        if declared_length is not None and declared_length > self.max_body_size_bytes:
            await self._send_too_large(request, scope, receive, send)
            return

        received_bytes = 0
        buffered_body = bytearray()
        received_request_message = False
        terminal_message: Message | None = None
        while True:
            message = await receive()
            if message["type"] != "http.request":
                terminal_message = message
                break

            received_request_message = True
            body = message.get("body", b"")
            received_bytes += len(body)
            if received_bytes > self.max_body_size_bytes:
                await self._send_too_large(request, scope, receive, send)
                return

            buffered_body.extend(body)
            if not message.get("more_body", False):
                break

        buffered_messages: list[Message] = []
        if received_request_message:
            buffered_messages.append(
                {
                    "type": "http.request",
                    "body": bytes(buffered_body),
                    "more_body": terminal_message is not None,
                }
            )
        if terminal_message is not None:
            buffered_messages.append(terminal_message)

        replay_index = 0

        async def replay_receive() -> Message:
            nonlocal replay_index
            if replay_index < len(buffered_messages):
                message = buffered_messages[replay_index]
                replay_index += 1
                return message
            return await receive()

        await self.app(scope, replay_receive, send)

    @staticmethod
    def _declared_content_length(scope: Scope) -> int | None:
        lengths: list[int] = []
        for name, value in scope.get("headers", []):
            if name.lower() != b"content-length":
                continue
            try:
                declared = value.decode("ascii").strip()
                if declared.isdecimal():
                    lengths.append(int(declared))
            except (UnicodeDecodeError, ValueError):
                continue
        return max(lengths) if lengths else None

    @staticmethod
    async def _send_too_large(
        request: StarletteRequest,
        scope: Scope,
        receive: Receive,
        send: Send,
    ) -> None:
        response = _problem_response(
            request,
            status_code=413,
            code="REQUEST_TOO_LARGE",
            title="Payload too large",
            detail="The request body exceeds the allowed size.",
        )
        await response(scope, receive, send)


def _problem_response(
    request: Request,
    *,
    status_code: int,
    code: str,
    title: str,
    detail: str,
    field_errors: list[FieldError] | None = None,
    headers: dict[str, str] | None = None,
) -> JSONResponse:
    problem = ProblemDetails(
        type=f"https://api.flowforge.example/problems/{code.lower().replace('_', '-')}",
        title=title,
        status=status_code,
        code=code,
        detail=detail,
        instance=request.url.path,
        correlation_id=getattr(request.state, "correlation_id", str(uuid.uuid4())),
        field_errors=field_errors,
    )
    return JSONResponse(
        status_code=status_code,
        content=problem.model_dump_for_api(),
        headers=headers,
    )


def _validation_field_error(error: dict[str, Any]) -> FieldError:
    location = error.get("loc", ())
    field = ".".join(str(part) for part in location if part not in {"body", "query", "path"})
    error_type = str(error.get("type", ""))

    if error_type == "missing":
        code, message = "REQUIRED", "Field is required."
    elif error_type in {"string_too_long", "too_long"}:
        code, message = "TOO_LONG", "Value is too long."
    elif error_type in {"string_too_short", "too_short"}:
        code, message = "TOO_SHORT", "Value is too short."
    elif error_type == "json_invalid":
        code, message = "INVALID_JSON", "Request body must be valid JSON."
    else:
        code, message = "INVALID", "Value is invalid."

    return FieldError(field=field or "request", code=code, message=message)


def create_app(
    settings: Settings | None = None,
    provider: LLMProvider | None = None,
) -> FastAPI:
    resolved_settings = settings or get_settings()
    configure_logging(resolved_settings.log_level)

    if provider is None:
        if resolved_settings.ai_provider == "mock" and resolved_settings.app_env == "development":
            from app.providers.development_mock import DevelopmentMockProvider

            provider = DevelopmentMockProvider()
        elif resolved_settings.ai_provider == "gemini" and resolved_settings.gemini_key_configured:
            provider = GeminiProvider(resolved_settings)
        elif resolved_settings.ai_provider == "openai" and resolved_settings.openai_key_configured:
            from app.providers.openai_provider import OpenAIProvider

            provider = OpenAIProvider(resolved_settings)

    @asynccontextmanager
    async def lifespan(_: FastAPI):
        yield
        close = getattr(provider, "aclose", None)
        if callable(close):
            await close()

    application = FastAPI(title=resolved_settings.app_name, lifespan=lifespan)
    application.state.settings = resolved_settings
    application.state.provider = provider
    application.state.text_generation_service = (
        TextGenerationService(provider, resolved_settings.provider_model)
        if provider is not None
        else None
    )
    structured_provider = getattr(provider, "generate_structured_json", None)
    application.state.workflow_generation_service = (
        WorkflowGenerationService(
            cast(StructuredOutputProvider, provider),
            resolved_settings.gemini_model,
        )
        if resolved_settings.ai_provider in {"gemini", "mock"} and callable(structured_provider)
        else None
    )
    application.state.workflow_assistant_service = (
        WorkflowAssistantService(
            cast(StructuredOutputProvider, provider),
            resolved_settings.gemini_model,
        )
        if resolved_settings.ai_provider in {"gemini", "mock"} and callable(structured_provider)
        else None
    )
    application.state.workflow_failure_explanation_service = (
        WorkflowFailureExplanationService(
            cast(StructuredOutputProvider, provider),
            resolved_settings.gemini_model,
        )
        if resolved_settings.ai_provider in {"gemini", "mock"} and callable(structured_provider)
        else None
    )
    application.state.workflow_optimization_service = (
        WorkflowOptimizationService(
            cast(StructuredOutputProvider, provider),
            resolved_settings.gemini_model,
        )
        if resolved_settings.ai_provider in {"gemini", "mock"} and callable(structured_provider)
        else None
    )
    application.include_router(health_router)
    application.include_router(internal_router)
    application.add_middleware(
        RequestBodySizeLimitMiddleware,
        max_body_size_bytes=resolved_settings.max_request_body_bytes,
    )

    @application.exception_handler(AIServiceError)
    async def service_error_handler(request: Request, exc: AIServiceError) -> JSONResponse:
        return _problem_response(
            request,
            status_code=exc.status_code,
            code=exc.code,
            title=exc.title,
            detail=exc.detail,
            headers=exc.headers,
        )

    @application.exception_handler(RequestValidationError)
    async def validation_error_handler(
        request: Request,
        exc: RequestValidationError,
    ) -> JSONResponse:
        return _problem_response(
            request,
            status_code=400,
            code="VALIDATION_ERROR",
            title="Validation failed",
            detail="One or more fields are invalid.",
            field_errors=[_validation_field_error(error) for error in exc.errors()],
        )

    @application.exception_handler(StarletteHTTPException)
    async def http_error_handler(
        request: Request,
        exc: StarletteHTTPException,
    ) -> JSONResponse:
        details = {
            404: ("NOT_FOUND", "Not found", "The requested resource was not found."),
            405: ("METHOD_NOT_ALLOWED", "Method not allowed", "The method is not allowed."),
        }
        code, title, detail = details.get(
            exc.status_code,
            ("HTTP_ERROR", "Request failed", "The request could not be completed."),
        )
        return _problem_response(
            request,
            status_code=exc.status_code,
            code=code,
            title=title,
            detail=detail,
            headers=exc.headers,
        )

    @application.middleware("http")
    async def request_context(request: Request, call_next: Any) -> JSONResponse:
        incoming_id = request.headers.get("X-Correlation-ID")
        try:
            correlation_id = str(uuid.UUID(incoming_id)) if incoming_id else str(uuid.uuid4())
        except (AttributeError, ValueError):
            correlation_id = str(uuid.uuid4())
        request.state.correlation_id = correlation_id
        started = time.perf_counter()

        try:
            response = await call_next(request)
        except Exception as exc:
            _logger.error(
                "request.failed",
                extra={
                    "correlation_id": correlation_id,
                    "method": request.method,
                    "path": request.url.path,
                    "exception_type": type(exc).__name__,
                },
            )
            response = _problem_response(
                request,
                status_code=500,
                code="INTERNAL_ERROR",
                title="Internal server error",
                detail="The request could not be completed.",
            )

        duration_ms = round((time.perf_counter() - started) * 1000, 2)
        response.headers["X-Correlation-ID"] = correlation_id
        _logger.info(
            "request.completed",
            extra={
                "correlation_id": correlation_id,
                "method": request.method,
                "path": request.url.path,
                "status_code": response.status_code,
                "duration_ms": duration_ms,
            },
        )
        return response

    return application


app = create_app()