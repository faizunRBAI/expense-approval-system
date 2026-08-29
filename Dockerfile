# syntax=docker/dockerfile:1

# ---------- Build stage ----------
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build

# Dependency layer — changes far less often than the sources.
COPY pom.xml ./
RUN mvn -B -ntp -DskipTests dependency:go-offline

COPY src ./src
RUN mvn -B -ntp -DskipTests clean package \
    && cp target/expense-approval-system-*.jar /build/app.jar

# ---------- Runtime stage ----------
FROM eclipse-temurin:21.0.5_11-jre-jammy

ENV APP_HOME=/opt/app \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseContainerSupport"

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 1001 app \
    && useradd --system --uid 1001 --gid app --home-dir /opt/app --shell /usr/sbin/nologin app \
    && mkdir -p /opt/app

WORKDIR /opt/app
COPY --from=build --chown=app:app /build/app.jar /opt/app/app.jar

USER app
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=5 \
    CMD curl --fail --silent http://127.0.0.1:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "/opt/app/app.jar"]
