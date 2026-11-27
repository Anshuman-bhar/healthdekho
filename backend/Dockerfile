# syntax=docker/dockerfile:1.7
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY backend/pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -q dependency:go-offline
COPY backend/src src
# Tests run in CI and locally (`mvn verify`); the image build only packages.
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -DskipTests -Djacoco.skip=true package

FROM eclipse-temurin:21-jre
# curl is used only by the container health check.
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && apt-get install -y --no-install-recommends --only-upgrade perl-base \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=build /src/target/healthdekho-1.0.0.jar app.jar
USER 10001:10001
EXPOSE 8080
# No secrets are baked in: database, JWT and AWS settings are supplied as environment variables at run time.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

ENTRYPOINT ["java", "-jar", "app.jar"]
