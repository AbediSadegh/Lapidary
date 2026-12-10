# The Lapidary online server in a container:
#   docker build -t lapidary-server .
#   docker run -p 8080:8080 lapidary-server
# Settings are environment variables, such as -e LAPIDARY_MAX_GAMES=50 (see the README).

# The jar is the same on every platform, so it is built once, natively, on the machine running the build.
FROM --platform=$BUILDPLATFORM eclipse-temurin:27-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
# The desktop game's build file is needed to configure the build; its sources are not.
COPY app/build.gradle.kts app/
COPY engine engine
COPY assistant assistant
COPY server server
# CI runs the tests; the image only needs the jar.
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon --quiet :server:bootJar \
 && java -Djarmode=tools -jar server/build/libs/lapidary-server.jar extract --layers --launcher --destination /layers

FROM eclipse-temurin:27-jre
WORKDIR /app
# Libraries change less often than the server's own code: each gets its own layer.
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
# Not root: any unprivileged user will do, as the server writes nothing to disk.
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]
