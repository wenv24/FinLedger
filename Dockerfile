FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -XX:+UseSerialGC"

WORKDIR /app
COPY --from=build /workspace/target/finledger-1.0.0.jar app.jar

EXPOSE 8080 7860
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
