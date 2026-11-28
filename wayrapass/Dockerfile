FROM eclipse-temurin:21-jdk-jammy AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src/ src/
RUN ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre-jammy

RUN groupadd --system wayrapass && useradd --system --gid wayrapass --create-home wayrapass
WORKDIR /app

COPY --from=build --chown=wayrapass:wayrapass /workspace/target/wayrapass-0.0.1-SNAPSHOT.jar app.jar

USER wayrapass

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
