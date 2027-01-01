plugins {
    java
    id("org.springframework.boot") version "4.1.3"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "io.github.vojtechjanku"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Spring Boot 4 split the old "web" starter: webmvc is the servlet (Tomcat) stack.
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    // "Continue with Google".
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // The links for a forgotten password go out by email (SMTP).
    implementation("org.springframework.boot:spring-boot-starter-mail")
    // Boot 4 only auto-configures Flyway when its starter is present; the Postgres
    // support lives in a separate Flyway module.
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.1")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    // Starts compose.yaml's Postgres for `./gradlew bootRun`. Never packaged in the jar.
    developmentOnly("org.springframework.boot:spring-boot-docker-compose")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    // End-to-end tests: a real Chromium driving the real pages against the app on a random port.
    testImplementation("com.microsoft.playwright:playwright:1.65.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Playwright.create() would otherwise download Chromium, Firefox and WebKit (~1 GB) on
    // first use. The tests drive Chromium only, which playwrightInstall installs.
    dependsOn("playwrightInstall")
    environment("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
    // Print the full cause chain of a failing test, so the CI log names the real error.
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    useJUnitPlatform { excludeTags("screenshots") }
}

// Retakes the README's screenshots into docs/screenshots: `./gradlew screenshots`.
tasks.register<Test>("screenshots") {
    group = "documentation"
    description = "Takes the README's screenshots with Playwright."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("screenshots") }
    outputs.upToDateWhen { false }
}

// Installs the Chromium the Playwright tests drive. The tests would download it on first use
// anyway; this task exists for CI, where `--with-deps` also installs the system libraries
// Chromium needs (it runs apt-get through sudo, so only on CI, which sets CI=true).
tasks.register<JavaExec>("playwrightInstall") {
    group = "verification"
    description = "Installs Chromium for the Playwright end-to-end tests."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.microsoft.playwright.CLI"
    args = if (System.getenv("CI") == "true") listOf("install", "--with-deps", "chromium")
           else listOf("install", "chromium")
}

// Only the executable jar is needed; skip the plain one so the Dockerfile can copy *.jar.
tasks.named<Jar>("jar") {
    enabled = false
}
