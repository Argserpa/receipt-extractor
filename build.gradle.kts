import org.springframework.boot.gradle.plugin.ResolveMainClassName
import org.springframework.boot.gradle.tasks.run.BootRun

plugins {
    kotlin("jvm") version "2.4.0"
    kotlin("plugin.spring") version "2.4.0"
    id("org.springframework.boot") version "4.2.0"
}

group = "dev.robert"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(26)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    implementation(platform("org.springframework.ai:spring-ai-bom:2.1.0"))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    // Arranca compose.yaml (Postgres) con bootRun y configura la conexión; no va en el jar ni en los tests
    developmentOnly(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)) // bootRunAnthropic resuelve developmentOnly por su cuenta: sin el BOM no encuentra la versión
    developmentOnly("org.springframework.boot:spring-boot-docker-compose")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")

    // Proveedores del modelo: se elige uno con spring.ai.model.chat (openai/llama local por defecto, anthropic con el perfil "anthropic")
    implementation("org.springframework.ai:spring-ai-starter-model-anthropic") // perfil "anthropic"
    implementation("org.springframework.ai:spring-ai-starter-model-openai") // llama-server local (API compatible con OpenAI), por defecto
    // Embeddings de la política de gastos (día 10): Ollama local y pgvector en el mismo Postgres
    implementation("org.springframework.ai:spring-ai-starter-model-ollama")
    implementation("org.springframework.ai:spring-ai-starter-vector-store-pgvector")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jdbc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

tasks.test {
    useJUnitPlatform()
}
// Aparece en la ventana Gradle del IDE (Tasks > application) junto a bootRun, que usa la LLM local
tasks.register<BootRun>("bootRunAnthropic") {
    group = "application"
    description = "Runs this project as a Spring Boot application using the Anthropic API (profile 'anthropic')."
    // Igual que bootRun, pero sin depender de esa tarea (si no, Gradle arrancaría también bootRun)
    // + developmentOnly, como bootRun: sin spring-boot-docker-compose no arrancaría Postgres
    classpath = sourceSets.main.get().runtimeClasspath + configurations["developmentOnly"]
    mainClass.set(tasks.named<ResolveMainClassName>("resolveMainClassName").flatMap { task -> task.outputFile.map { it.asFile.readText().trim() } })
    systemProperty("spring.profiles.active", "anthropic")
}
