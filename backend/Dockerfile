FROM maven:3.10.2-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn --batch-mode --no-transfer-progress -DskipTests package \
    && mv target/backend-*.jar /workspace/app.jar

FROM eclipse-temurin:21.0.8_9-jre-alpine-3.22

RUN addgroup -S -g 10001 flowforge \
    && adduser -S -D -H -u 10001 -G flowforge flowforge

WORKDIR /app
COPY --from=build --chown=10001:10001 /workspace/app.jar /app/app.jar

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/tmp"

USER 10001:10001
EXPOSE 8080
STOPSIGNAL SIGTERM
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]