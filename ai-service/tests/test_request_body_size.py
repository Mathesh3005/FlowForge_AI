import asyncio
import json

from fastapi.testclient import TestClient

from app.core.config import Settings
from app.main import create_app
from tests.conftest import FakeProvider, SERVICE_SECRET

_LIMIT = 128
_PATH = "/internal/v1/text/generate"


def _client(settings: Settings) -> TestClient:
    return TestClient(
        create_app(
            settings=settings.model_copy(update={"max_request_body_bytes": _LIMIT}),
            provider=FakeProvider(),
        )
    )


def _raw_asgi_request(
    app,
    body: bytes,
    headers: list[tuple[bytes, bytes]],
    chunks: list[bytes] | None = None,
    path: str = _PATH,
) -> tuple[int, dict[str, str], bytes]:
    async def run() -> tuple[int, dict[str, str], bytes]:
        request_chunks = chunks or [body]
        messages = [
            {
                "type": "http.request",
                "body": chunk,
                "more_body": index < len(request_chunks) - 1,
            }
            for index, chunk in enumerate(request_chunks)
        ]
        index = 0
        sent: list[dict] = []

        async def receive() -> dict:
            nonlocal index
            if index < len(messages):
                message = messages[index]
                index += 1
                return message
            return {"type": "http.disconnect"}

        async def send(message: dict) -> None:
            sent.append(message)

        scope = {
            "type": "http",
            "asgi": {"version": "3.0", "spec_version": "2.3"},
            "http_version": "1.1",
            "method": "POST",
            "scheme": "http",
            "path": path,
            "raw_path": path.encode(),
            "query_string": b"",
            "root_path": "",
            "headers": headers,
            "client": ("127.0.0.1", 12345),
            "server": ("testserver", 80),
        }
        await app(scope, receive, send)
        response_headers: dict[str, str] = {}
        response_body = bytearray()
        status_code = 0
        for message in sent:
            if message["type"] == "http.response.start":
                status_code = message["status"]
                response_headers = {
                    key.decode().lower(): value.decode()
                    for key, value in message.get("headers", [])
                }
            elif message["type"] == "http.response.body":
                response_body.extend(message.get("body", b""))
        return status_code, response_headers, bytes(response_body)

    return asyncio.run(run())


def _auth_headers() -> list[tuple[bytes, bytes]]:
    return [(b"authorization", f"Bearer {SERVICE_SECRET}".encode())]


def _large_body() -> bytes:
    return json.dumps({"prompt": "x" * 200}).encode()


def test_normal_sized_request_is_accepted(settings: Settings) -> None:
    with _client(settings) as client:
        response = client.post(
            _PATH,
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json={"prompt": "small prompt"},
        )

    assert response.status_code == 200


def test_oversized_authenticated_request_is_rejected(settings: Settings) -> None:
    with _client(settings) as client:
        response = client.post(
            _PATH,
            headers={"Authorization": f"Bearer {SERVICE_SECRET}"},
            json={"prompt": "x" * 200},
        )

    assert response.status_code == 413
    assert response.json()["code"] == "REQUEST_TOO_LARGE"
    assert response.json()["correlationId"] == response.headers["x-correlation-id"]


def test_oversized_unauthenticated_request_is_rejected(settings: Settings) -> None:
    with _client(settings) as client:
        response = client.post(_PATH, json={"prompt": "x" * 200})

    assert response.status_code == 413
    assert response.json()["code"] == "REQUEST_TOO_LARGE"


def test_streamed_oversized_request_without_content_length_is_rejected(
    settings: Settings,
) -> None:
    body = _large_body()
    app = create_app(
        settings=settings.model_copy(update={"max_request_body_bytes": _LIMIT}),
        provider=FakeProvider(),
    )
    status, _, response_body = _raw_asgi_request(
        app,
        body,
        [(b"content-type", b"application/json"), *_auth_headers()],
        chunks=[body[:80], body[80:]],
    )

    assert status == 413
    assert json.loads(response_body)["code"] == "REQUEST_TOO_LARGE"


def test_underreported_content_length_does_not_bypass_limit(settings: Settings) -> None:
    body = _large_body()
    app = create_app(
        settings=settings.model_copy(update={"max_request_body_bytes": _LIMIT}),
        provider=FakeProvider(),
    )
    status, _, response_body = _raw_asgi_request(
        app,
        body,
        [
            (b"content-type", b"application/json"),
            (b"content-length", b"1"),
            *_auth_headers(),
        ],
        chunks=[body[:80], body[80:]],
    )

    assert status == 413
    assert json.loads(response_body)["code"] == "REQUEST_TOO_LARGE"


def test_overreported_content_length_is_rejected(settings: Settings) -> None:
    body = json.dumps({"prompt": "small"}).encode()
    app = create_app(
        settings=settings.model_copy(update={"max_request_body_bytes": _LIMIT}),
        provider=FakeProvider(),
    )
    status, _, response_body = _raw_asgi_request(
        app,
        body,
        [
            (b"content-type", b"application/json"),
            (b"content-length", str(_LIMIT + 1).encode()),
            *_auth_headers(),
        ],
    )

    assert status == 413
    assert json.loads(response_body)["code"] == "REQUEST_TOO_LARGE"


def test_oversized_body_is_rejected_before_unknown_route_handling(settings: Settings) -> None:
    body = _large_body()
    app = create_app(
        settings=settings.model_copy(update={"max_request_body_bytes": _LIMIT}),
        provider=FakeProvider(),
    )
    status, _, response_body = _raw_asgi_request(
        app,
        body,
        [(b"content-type", b"application/json")],
        path="/not-found",
    )

    assert status == 413
    assert json.loads(response_body)["code"] == "REQUEST_TOO_LARGE"


def test_chunked_oversized_request_is_rejected(settings: Settings) -> None:
    body = _large_body()
    app = create_app(
        settings=settings.model_copy(update={"max_request_body_bytes": _LIMIT}),
        provider=FakeProvider(),
    )
    status, _, response_body = _raw_asgi_request(
        app,
        body,
        [
            (b"content-type", b"application/json"),
            (b"transfer-encoding", b"chunked"),
            *_auth_headers(),
        ],
        chunks=[body[:64], body[64:128], body[128:]],
    )

    assert status == 413
    assert json.loads(response_body)["code"] == "REQUEST_TOO_LARGE"


def test_health_endpoint_is_not_limited_by_body_size(settings: Settings) -> None:
    with _client(settings) as client:
        response = client.request(
            "GET",
            "/health/live",
            content=b"x" * (_LIMIT + 1),
        )

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}
