# Build and runtime stay on the supported Java 25 LTS update stream. Rebuild with --pull for updates.
FROM maven:3.10.0-eclipse-temurin-25-noble AS build
WORKDIR /workspace
ENV RUN_FIREBASE_LIVE_SMOKE=false RUN_MIGRATION_EMULATOR_TEST=false
COPY pom.xml ./
COPY src ./src
RUN mvn -B -ntp clean verify

FROM eclipse-temurin:25-jre-noble AS runtime
RUN if ! getent group 1000 >/dev/null; then groupadd --gid 1000 app; fi \
    && useradd --uid 10001 --gid 1000 --no-create-home --home-dir /app app
WORKDIR /app
COPY --from=build --chown=10001:1000 /workspace/target/guild-seed-finder-api-0.1.0-SNAPSHOT.jar /app/app.jar
COPY --chown=10001:1000 docker/entrypoint.sh /app/entrypoint.sh
ENV SPRING_PROFILES_ACTIVE=live SERVER_ADDRESS=0.0.0.0 PORT=10000
ENV JAVA_TOOL_OPTIONS="-Xms64m -Xmx256m -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -Xss512k -XX:ActiveProcessorCount=1 -XX:+ExitOnOutOfMemoryError"
USER 10001:1000
EXPOSE 10000
ENTRYPOINT ["/bin/sh", "/app/entrypoint.sh"]
