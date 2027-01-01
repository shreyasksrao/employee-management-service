# syntax=docker/dockerfile:1
# Builds the service from source for compose.yaml, so trying it needs only Docker.
# Releases use the Dockerfile in the repository root with an already tested JAR.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir -p /app/logs && chown 10001:10001 /app/logs
COPY --from=build /src/target/employee-management-service.jar /app/employee-management-service.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/employee-management-service.jar"]
