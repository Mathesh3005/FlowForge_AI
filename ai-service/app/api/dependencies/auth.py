import hashlib
import hmac

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.core.config import Settings
from app.core.exceptions import InvalidServiceCredentialError, ServiceNotReadyError

_bearer_scheme = HTTPBearer(auto_error=False)


def get_settings(request: Request) -> Settings:
    return request.app.state.settings


async def require_service_auth(
    credentials: HTTPAuthorizationCredentials | None = Depends(_bearer_scheme),
    settings: Settings = Depends(get_settings),
) -> None:
    configured_secret = settings.ai_service_shared_secret
    if configured_secret is None or not settings.service_secret_configured:
        raise ServiceNotReadyError()

    if credentials is None or credentials.scheme.lower() != "bearer":
        raise InvalidServiceCredentialError()

    supplied_digest = hashlib.sha256(credentials.credentials.encode("utf-8")).digest()
    configured_digest = hashlib.sha256(
        configured_secret.get_secret_value().encode("utf-8")
    ).digest()
    if not hmac.compare_digest(supplied_digest, configured_digest):
        raise InvalidServiceCredentialError()