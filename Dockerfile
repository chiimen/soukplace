FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /project
COPY pom.xml .
COPY src src
RUN mvn -B -ntp verify -DskipITs

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /project/target/soukplace-*.jar app.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
