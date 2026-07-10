# Multi-stage build for the Spring Boot service in backend/.
# Build context is the REPO ROOT (compose sets context: .), hence backend/ prefixes.

# ---- Build stage: JDK + Gradle wrapper -------------------------------------
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /app

# Copy only the build definition first so the dependency layer is cached
# until build.gradle / settings.gradle / the wrapper change.
COPY backend/gradlew ./
COPY backend/gradle/ gradle/
COPY backend/build.gradle backend/settings.gradle ./
RUN ./gradlew dependencies --no-daemon

# Source changes only invalidate layers from here down.
COPY backend/src/ src/
RUN ./gradlew bootJar --no-daemon

# ---- Runtime stage: JRE only, non-root -------------------------------------
FROM eclipse-temurin:17-jre-jammy

# curl is required by the HEALTHCHECK below (and by compose's healthcheck).
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --no-create-home app

WORKDIR /app
# bootJar produces exactly one jar (the plain jar task is not run). If the build
# stage ever switches to `./gradlew build`, pin archiveFileName instead of globbing.
COPY --from=build /app/build/libs/*.jar app.jar

USER app
EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=3s --retries=3 --start-period=30s \
    CMD curl -fsS http://localhost:8080/health || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
