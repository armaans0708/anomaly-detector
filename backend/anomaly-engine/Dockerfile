# ── Stage 1: Build ────────────────────────────────────────────────────────────
FROM maven:3.9.6-eclipse-temurin-17 AS builder

WORKDIR /build

# Install common module first
COPY backend/common/pom.xml     ./backend/common/pom.xml
COPY backend/common/src         ./backend/common/src
RUN mvn -f ./backend/common/pom.xml install -q

# Build anomaly-engine
COPY backend/anomaly-engine/pom.xml ./backend/anomaly-engine/pom.xml
COPY backend/anomaly-engine/src     ./backend/anomaly-engine/src
RUN mvn -f ./backend/anomaly-engine/pom.xml package -DskipTests -q

# ── Stage 2: Runtime ──────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-jammy

WORKDIR /app

RUN groupadd -r appgroup && useradd -r -g appgroup appuser

COPY --from=builder /build/backend/anomaly-engine/target/*.jar app.jar

RUN chown appuser:appgroup app.jar
USER appuser

EXPOSE 8082

ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-XX:+UseG1GC", \
  "-Dspring.profiles.active=${SPRING_PROFILES_ACTIVE:-dev}", \
  "-jar", "app.jar"]
