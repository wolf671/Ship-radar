FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# Tests need Docker (Testcontainers), so they run with ./mvnw verify, not in the image build
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -q -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /srv
RUN useradd --system --no-create-home app
COPY --from=build /src/target/backend.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
