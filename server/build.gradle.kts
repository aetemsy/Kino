import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_17

dependencies {
    testImplementation(libs.junit)
}

// Runs the server on a computer: ./gradlew :server:demo --args="/path/to/films 8080"
tasks.register<JavaExec>("demo") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "app.kino.server.DemoKt"
}
