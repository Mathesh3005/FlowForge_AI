class AIServiceError(Exception):
    def __init__(
        self,
        *,
        status_code: int,
        code: str,
        title: str,
        detail: str,
        headers: dict[str, str] | None = None,
    ) -> None:
        super().__init__(detail)
        self.status_code = status_code
        self.code = code
        self.title = title
        self.detail = detail
        self.headers = headers


class ServiceNotReadyError(AIServiceError):
    def __init__(self) -> None:
        super().__init__(
            status_code=503,
            code="SERVICE_NOT_READY",
            title="Service unavailable",
            detail="The AI service is not configured for this operation.",
        )


class InvalidServiceCredentialError(AIServiceError):
    def __init__(self) -> None:
        super().__init__(
            status_code=401,
            code="UNAUTHORIZED",
            title="Unauthorized",
            detail="A valid service credential is required.",
            headers={"WWW-Authenticate": "Bearer"},
        )


class ProviderTimeoutError(AIServiceError):
    def __init__(self) -> None:
        super().__init__(
            status_code=504,
            code="PROVIDER_TIMEOUT",
            title="Upstream timeout",
            detail="The AI provider request timed out.",
        )


class ProviderRateLimitError(AIServiceError):
    def __init__(self) -> None:
        super().__init__(
            status_code=429,
            code="PROVIDER_RATE_LIMITED",
            title="Upstream rate limit",
            detail="The AI provider is rate limited.",
        )


class ProviderInvalidResponseError(AIServiceError):
    def __init__(self) -> None:
        super().__init__(
            status_code=502,
            code="PROVIDER_INVALID_RESPONSE",
            title="Upstream provider failure",
            detail="The AI provider returned an invalid response.",
        )


class ProviderUpstreamError(AIServiceError):
    def __init__(self) -> None:
        super().__init__(
            status_code=502,
            code="PROVIDER_FAILURE",
            title="Upstream provider failure",
            detail="The AI provider request failed.",
        )