# Build stage: compile and package the simulator (tests run in CI, not here).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -q package -DskipTests

# Runtime stage: only the JRE and the application jar. No port: it only talks to the MQTT broker.
FROM eclipse-temurin:21-jre
# Java runs directly as the entrypoint. The bundled Pebble supervisor is unused.
RUN rm -f /usr/bin/pebble
# The security fixes of the Ubuntu packages of the base image (HE-864): the image is scanned in CI.
RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
RUN useradd --system --no-create-home hipereats
COPY --from=build /app/target/*.jar app.jar
USER hipereats
ENTRYPOINT ["java", "-jar", "app.jar"]
