# Can be adjusted with docker build --build-arg RUNTIME_IMAGE=mirror.com/openjdk:21
ARG BUILDER_IMAGE=eclipse-temurin:21-jdk
ARG RUNTIME_IMAGE=eclipse-temurin:21-jre

FROM ${BUILDER_IMAGE} AS builder

WORKDIR /app/

ARG KEYCLOAK_VERSION=26.8.3
ARG KEYCLOAK_CLIENT_VERSION=26.0.13
ARG MAVEN_CLI_OPTS="-ntp -B"

COPY .mvn .mvn
COPY mvnw .
COPY pom.xml .

RUN ./mvnw ${MAVEN_CLI_OPTS} -q dependency:go-offline

COPY src src

RUN ./mvnw ${MAVEN_CLI_OPTS} clean package -DskipTests \
    -Dkeycloak.version=${KEYCLOAK_VERSION} -Dkeycloak.client.version=${KEYCLOAK_CLIENT_VERSION} \
    -Dlicense.skipCheckLicense -Dcheckstyle.skip -Dmaven.test.skip=true -Dmaven.site.skip=true \
    -Dmaven.javadoc.skip=true -Dmaven.gitcommitid.skip=true

FROM ${RUNTIME_IMAGE}

ARG JAR=./target/keycloak-config-cli.jar
ENV JAVA_OPTS="" KEYCLOAK_SSL_VERIFY=true IMPORT_FILES_LOCATIONS=file:/config/*

# Let the Temurin entrypoint import certificates mounted in /certificates into
# the JVM truststore before starting keycloak-config-cli. The final `--` keeps
# arguments passed to `docker run` available to the application.
ENTRYPOINT ["/__cacert_entrypoint.sh", "sh", "-c", "exec java -Dpolyglot.engine.userResourceCache=/tmp/graalvm ${JAVA_OPTS:-} -jar /app/keycloak-config-cli.jar \"$@\"", "--"]

COPY --from=builder /app/target/keycloak-config-cli.jar /app/keycloak-config-cli.jar

# Bake an Application Class-Data-Sharing archive. keycloak-config-cli runs as a
# one-shot container, so every invocation re-loads the full JDK + Spring + KCC
# class set from the jar — the dominant cost of its cold start. A throwaway boot
# against an unreachable Keycloak class-loads that entire startup path and dumps
# it at JVM exit; at runtime the classes are memory-mapped from the archive
# instead of parsed and verified again. The connect failure is expected and
# ignored — only the loaded classes matter. The archive is consumed via
# JDK_JAVA_OPTIONS (read by the JVM itself), kept separate from JAVA_OPTS so a
# caller's own JAVA_OPTS still applies on top. A stale/incompatible archive only
# logs a warning and falls back to normal loading — never a hard failure.
RUN mkdir -p /tmp/cds \
    && printf '{ "realm": "cds-warmup" }\n' > /tmp/cds/cds-warmup.json \
    && KEYCLOAK_URL="http://127.0.0.1:1" \
       IMPORT_FILES_LOCATIONS="file:/tmp/cds/*.json" \
       KEYCLOAK_USER="cds" KEYCLOAK_PASSWORD="cds" \
       java -XX:ArchiveClassesAtExit=/app/kcc.jsa -jar /app/keycloak-config-cli.jar \
         > /tmp/cds/dump.log 2>&1 || true; \
    test -s /app/kcc.jsa || { echo "CDS archive was not produced:"; cat /tmp/cds/dump.log; exit 1; }; \
    chmod 0444 /app/kcc.jsa && rm -rf /tmp/cds
ENV JDK_JAVA_OPTIONS="-XX:SharedArchiveFile=/app/kcc.jsa"

USER 65534
