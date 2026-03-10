# ── Stage 1: Build ────────────────────────────────────────────────────────────
FROM maven:3.9.6-eclipse-temurin-17 AS builder

WORKDIR /build

# Copy common module first (dependency of log-producer)
COPY backend/common/pom.xml         ./backend/common/pom.xml
COPY backend/common/src             ./backend/common/src

# Install common into local Maven repo
RUN mvn -f ./backend/common/pom.xml install -q

# Copy log-producer source
COPY backend/log-producer/pom.xml   ./backend/log-producer/pom.xml
COPY backend/log-producer/src       ./backend/log-producer/src

# Build fat jar (skip tests — run in CI separately)
RUN mvn -f ./backend/log-producer/pom.xml package -DskipTests -q

# ── Stage 2: Runtime ──────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-jammy

WORKDIR /app

# Create non-root user for security
RUN groupadd -r appgroup && useradd -r -g appgroup appuser

COPY --from=builder /build/backend/log-producer/target/*.jar app.jar

RUN chown appuser:appgroup app.jar
USER appuser

EXPOSE 8081

# JVM tuning: limit heap for container, enable container-aware memory sizing
ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-XX:+UseG1GC", \
  "-Dspring.profiles.active=${SPRING_PROFILES_ACTIVE:-dev}", \
  "-jar", "app.jar"]
