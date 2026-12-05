FROM maven:3.9.9-eclipse-temurin-21 AS build

WORKDIR /workspace

COPY pom.xml ./
COPY app/pom.xml app/pom.xml
COPY routing-engine/pom.xml routing-engine/pom.xml
COPY app/src app/src
COPY routing-engine/src routing-engine/src
RUN mvn --batch-mode --no-transfer-progress --projects app --also-make package -DskipTests

FROM eclipse-temurin:21-jre-jammy

RUN groupadd --system nexus && useradd --system --gid nexus --create-home nexus

WORKDIR /app
COPY --from=build --chown=nexus:nexus /workspace/app/target/app-0.0.1-SNAPSHOT.jar app.jar

USER nexus

EXPOSE 8080

# ARCHITECTURE §16.2: size the heap from the container's memory limit, not the host's.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
