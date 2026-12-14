# syntax=docker/dockerfile:1

# Maven comes with the image, on the release line the wrapper pins. The wrapper would download it
# from Maven Central on every uncached build, and Central rate-limits shared CI addresses.
FROM maven:3.10-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY pom.xml ./
COPY src/ src/
# The cache mount keeps ~/.m2 (all dependencies) between builds. Tests need Docker and run in CI,
# not here.
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -DskipTests package
# Split the jar by how often its parts change, so that a code change only rebuilds the last layer.
RUN java -Djarmode=tools -jar target/waypoint-*.jar extract --layers \
      --destination target/extracted \
    && mv target/extracted/application/waypoint-*.jar target/extracted/application/waypoint.jar

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S waypoint && adduser -S -G waypoint -H waypoint
WORKDIR /app
COPY --from=build /workspace/target/extracted/dependencies/ ./
COPY --from=build /workspace/target/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/target/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/target/extracted/application/ ./
USER waypoint
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --start-interval=2s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health || exit 1
# Size the heap from the container's memory limit, and let the orchestrator restart the process
# after an OutOfMemoryError. JAVA_TOOL_OPTIONS can add further flags at run time.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "waypoint.jar"]
