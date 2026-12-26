# Build from the repository root: docker compose --profile app up -d --build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY fraud-common/pom.xml fraud-common/
COPY event-generator/pom.xml event-generator/
RUN mvn -q -B -pl event-generator -am dependency:go-offline
COPY fraud-common/src fraud-common/src
COPY event-generator/src event-generator/src
RUN mvn -q -B -pl event-generator -am package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 app
COPY --from=build /src/event-generator/target/event-generator-*.jar app.jar
USER app
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
