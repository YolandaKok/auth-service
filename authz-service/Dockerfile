# Build context is the repository root: docker build -f authz-service/Dockerfile .
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY authz-service/pom.xml authz-service/
COPY demo-app/pom.xml demo-app/
# Retries when Maven Central answers 429 Too Many Requests, so a rate limit does not fail the image build.
RUN for attempt in 1 2 3 4 5; do \
      ./mvnw -B -q -pl authz-service -am dependency:go-offline && exit 0; \
      echo "Maven download failed (attempt $attempt of 5); retrying" >&2; sleep $((attempt * 20)); \
    done; exit 1
COPY authz-service/src/ authz-service/src/
RUN ./mvnw -B -pl authz-service -am package -DskipTests \
    && cp authz-service/target/authz-service-*.jar /workspace/app.jar

FROM eclipse-temurin:25-jre
# Links the published package to the repository, so the release workflow's GITHUB_TOKEN may push it.
LABEL org.opencontainers.image.source="https://github.com/YolandaKok/auth-service"
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
