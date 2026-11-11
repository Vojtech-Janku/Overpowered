# syntax=docker/dockerfile:1

# --- Build stage: full JDK + Gradle, produces the jar ---
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY src src
# The cache mount keeps downloaded dependencies between builds without putting them in a layer.
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar
# Split the jar into layers: dependencies change rarely, our classes on every build,
# so a code change only rebuilds the small top layer.
RUN java -Djarmode=tools -jar build/libs/*.jar extract --layers --launcher --destination extracted

# --- Runtime stage: JRE only, no build tools, no source ---
FROM eclipse-temurin:25-jre
RUN useradd --system --uid 1001 app
WORKDIR /app
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER app
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
