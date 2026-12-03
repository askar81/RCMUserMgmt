# Builds any one service: docker build --build-arg MODULE=identity-service .
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
COPY libs libs
COPY services services
ARG MODULE
# sharing=locked: Maven's local repository is not safe for concurrent builds (compose builds all four at once).
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -ntp -q -pl services/${MODULE} -am package -DskipTests

FROM eclipse-temurin:25-jre
ARG MODULE
RUN useradd --system --uid 10001 app
COPY --from=build /src/services/${MODULE}/target/${MODULE}.jar /app/app.jar
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
