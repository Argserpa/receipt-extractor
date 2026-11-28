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
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")

    // Proveedores del modelo: se elige uno con spring.ai.model.chat (openai/llama local por defecto, anthropic con el perfil "anthropic")
    implementation("org.springframework.ai:spring-ai-starter-model-anthropic") // perfil "anthropic"
    implementation("org.springframework.ai:spring-ai-starter-model-openai") // llama-server local (API compatible con OpenAI), por defecto
    // implementation("org.springframework.ai:spring-ai-starter-model-ollama")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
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
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set(tasks.named<ResolveMainClassName>("resolveMainClassName").flatMap { task -> task.outputFile.map { it.asFile.readText().trim() } })
    systemProperty("spring.profiles.active", "anthropic")
}
