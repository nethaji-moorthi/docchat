# Stage 1: build the jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
# Cached until pom.xml changes, so later builds are quicker
RUN mvn -B -q dependency:go-offline
COPY src src
# Tests run in GitHub Actions, not in the image build
RUN mvn -B -q package -DskipTests

# Stage 2: run it on a smaller image without Maven or the source code
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system docchat
USER docchat
COPY --from=build /app/target/docchat.jar app.jar
# Tuned for a 512 MB, 0.1 CPU host: capped heap, simplest garbage collector, faster startup
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
