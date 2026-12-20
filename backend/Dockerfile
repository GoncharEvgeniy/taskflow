FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -q dependency:go-offline
COPY src src
# The tests need Docker, so they run before the image is built, not inside it.
RUN ./mvnw -q package -DskipTests && \
    mv target/*.jar application.jar && \
    java -Djarmode=tools -jar application.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre
RUN useradd --uid 1001 --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
# One layer each, least often changed first, so a code change rebuilds only the last one.
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
# A number, because Kubernetes cannot check that a user name is not root.
USER 1001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "application.jar"]
