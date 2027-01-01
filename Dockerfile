# syntax=docker/dockerfile:1
ARG JAVA_IMAGE=eclipse-temurin:21-jre
FROM ${JAVA_IMAGE}

ARG RELEASE_VERSION=dev
ARG APP_JAR=target/employee-management-service.jar

LABEL org.opencontainers.image.title="Employee Management Service" \
      org.opencontainers.image.description="Spring Boot employee management API" \
      org.opencontainers.image.version="${RELEASE_VERSION}"

ENV JAVA_TOOL_OPTIONS="-XX:InitialRAMPercentage=20.0 -XX:MaxRAMPercentage=70.0 -XX:+ExitOnOutOfMemoryError" \
    EMPLOYEE_LOG_DIR=/var/log/employee-management-service \
    EMPLOYEE_LOG_FILE=/var/log/employee-management-service/employee-management-service.log

WORKDIR /app

RUN mkdir -p /var/log/employee-management-service \
    && chown 10001:10001 /var/log/employee-management-service \
    && chmod 0750 /var/log/employee-management-service

COPY --chown=10001:10001 --chmod=0444 ${APP_JAR} /app/employee-management-service.jar

USER 10001:10001
EXPOSE 8080
STOPSIGNAL SIGTERM
ENTRYPOINT ["java", "-jar", "/app/employee-management-service.jar"]
