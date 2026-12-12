FROM python:3.12.12-slim-bookworm AS build

WORKDIR /build
COPY pyproject.toml README.md requirements.lock ./
COPY app ./app
RUN python -m pip wheel --no-cache-dir --wheel-dir /wheels --requirement requirements.lock \
    && python -m pip wheel --no-cache-dir --no-deps --wheel-dir /wheels .

FROM python:3.12.12-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    APP_ENV=production \
    HOST=0.0.0.0 \
    PORT=8001

RUN groupadd --system --gid 10001 flowforge \
    && useradd --system --uid 10001 --gid flowforge --home-dir /home/flowforge \
       --create-home --shell /usr/sbin/nologin flowforge

WORKDIR /app
COPY --from=build /wheels /wheels
COPY requirements.lock /tmp/requirements.lock
RUN python -m pip install --no-cache-dir --no-index --find-links=/wheels --requirement /tmp/requirements.lock \
    && python -m pip install --no-cache-dir --no-index --find-links=/wheels --no-deps flowforge-ai-service \
    && rm -rf /wheels /tmp/requirements.lock

USER 10001:10001
EXPOSE 8001
STOPSIGNAL SIGTERM
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8001/health/ready', timeout=2)" || exit 1
ENTRYPOINT ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8001", "--workers", "2", "--timeout-keep-alive", "5", "--timeout-graceful-shutdown", "30"]