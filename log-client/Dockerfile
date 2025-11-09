# ---------- Build Stage ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Copy files from current directory (log-client)
COPY pom.xml .
COPY src ./src

# Build the application - SINGLE COMMAND
RUN mvn -q -DskipTests clean package spring-boot:repackage

# ---------- Runtime Stage ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /build/target/log-client-1.0.0.jar app.jar

EXPOSE 8081

HEALTHCHECK --interval=30s --timeout=10s --retries=3 \
  CMD curl -fsS http://localhost:8081/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]