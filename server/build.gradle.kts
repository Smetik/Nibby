import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin)
    application
}

application { mainClass.set("nibby.ApplicationKt") }
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_21) } }

dependencies {
    implementation(libs.ktor.netty)
    implementation(libs.ktor.auth.jwt)
    implementation(libs.ktor.status.pages)
    implementation(libs.serialization.json)
    implementation(libs.exposed.jdbc)
    implementation(libs.hikari)
    implementation(libs.postgresql)
    implementation(libs.flyway.postgres)
    implementation(libs.argon)
    implementation(libs.mail)
    runtimeOnly(libs.logback)
    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test"))
    testImplementation(libs.ktor.tests)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
    val integrationUrl = providers.environmentVariable("TEST_DATABASE_URL")
    inputs.property("postgresIntegrationEnabled", integrationUrl.isPresent)
    outputs.upToDateWhen { !integrationUrl.isPresent }
}
