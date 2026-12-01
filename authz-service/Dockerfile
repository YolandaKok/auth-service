# Build context is the repository root: docker build -f authz-service/Dockerfile .
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY authz-service/pom.xml authz-service/
COPY demo-app/pom.xml demo-app/
COPY admin-ui/pom.xml admin-ui/
RUN ./mvnw -B -q -pl authz-service -am dependency:go-offline
COPY authz-service/src/ authz-service/src/
RUN ./mvnw -B -pl authz-service -am package -DskipTests \
    && cp authz-service/target/authz-service-*.jar /workspace/app.jar

FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
