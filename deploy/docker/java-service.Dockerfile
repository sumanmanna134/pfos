FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89 AS extractor
WORKDIR /work
ARG JAR_PATH
COPY ${JAR_PATH} app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89

ARG SERVICE_NAME=pfos-service
ARG VERSION=dev
ARG VCS_REF=unknown

LABEL org.opencontainers.image.title="pfos-${SERVICE_NAME}" \
      org.opencontainers.image.version="${VERSION}" \
      org.opencontainers.image.revision="${VCS_REF}" \
      org.opencontainers.image.source="https://github.com/sumanmanna134/pfos"

RUN apk upgrade --no-cache \
  && addgroup -g 10001 -S pfos \
  && adduser -u 10001 -S -G pfos -h /app pfos
WORKDIR /app

COPY --from=extractor --chown=10001:10001 /work/extracted/dependencies/ ./
COPY --from=extractor --chown=10001:10001 /work/extracted/spring-boot-loader/ ./
COPY --from=extractor --chown=10001:10001 /work/extracted/snapshot-dependencies/ ./
COPY --from=extractor --chown=10001:10001 /work/extracted/application/ ./

ENV MANAGEMENT_PORT=8081 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=25.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

USER 10001:10001
EXPOSE 8080 8081

HEALTHCHECK --interval=10s --timeout=5s --start-period=25s --retries=6 \
  CMD wget -qO- "http://127.0.0.1:${MANAGEMENT_PORT}/actuator/health" >/dev/null || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
