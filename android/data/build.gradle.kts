import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.net.URI

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

room {
    schemaDirectory("$projectDir/schemas")
}

val productionApi = "https://nibby-api.onrender.com/api/v1/"
val debugApi = providers.gradleProperty("NIBBY_API_BASE_URL").orElse(productionApi).get()
val debugApiUri = URI(debugApi)
val debugCleartext = debugApiUri.scheme == "http" && debugApiUri.host in setOf("10.0.2.2", "127.0.0.1", "localhost")
require(
    (debugApiUri.scheme == "https" || debugCleartext) &&
        debugApiUri.host != null && debugApiUri.rawUserInfo == null &&
        debugApiUri.rawQuery == null && debugApiUri.rawFragment == null &&
        debugApiUri.rawPath == "/api/v1/" && (debugApiUri.port == -1 || debugApiUri.port in 1..65535),
) { "NIBBY_API_BASE_URL должен быть адресом HTTPS или локальным HTTP с путем /api/v1/" }

android {
    namespace = "ru.ngknn.nibby.data"
    compileSdk =
        libs.versions.compileSdk
            .get()
            .toInt()

    defaultConfig {
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        buildConfigField("String", "API_BASE_URL", "\"$productionApi\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions.targetSdk =
        libs.versions.targetSdk
            .get()
            .toInt()

    buildFeatures {
        buildConfig = true
    }

    sourceSets["androidTest"].assets.srcDir("schemas")

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"$debugApi\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }
}

kotlin {
    jvmToolchain(
        libs.versions.jdk
            .get()
            .toInt(),
    )
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvmTarget.get()))
    }
}

dependencies {
    implementation(libs.camera.camera2)
    implementation(libs.camera.view)
    implementation(libs.barcode.scanning)
    implementation(project(":domain"))
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.datastore.preferences)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.okhttp.mockwebserver)
}

val localNetworkTests = providers.environmentVariable("NIBBY_LOCAL_NETWORK_TESTS").orElse("0")
tasks.withType<Test>().configureEach {
    inputs.property("localNetworkTests", localNetworkTests)
    outputs.upToDateWhen { localNetworkTests.get() != "1" }
}
