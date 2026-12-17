import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

val releaseKeystore = providers.environmentVariable("NIBBY_RELEASE_KEYSTORE")
val releaseStorePassword = providers.environmentVariable("NIBBY_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = providers.environmentVariable("NIBBY_RELEASE_KEY_ALIAS")
val releaseKeyPassword = providers.environmentVariable("NIBBY_RELEASE_KEY_PASSWORD")
val signingValues = listOf(releaseKeystore, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
val releaseSigningEnabled = signingValues.any { !it.orNull.isNullOrBlank() }
if (releaseSigningEnabled) {
    require(signingValues.all { !it.orNull.isNullOrBlank() }) {
        "Set all four NIBBY_RELEASE_* environment variables to sign the release"
    }
}

android {
    namespace = "ru.ngknn.nibby"
    compileSdk =
        libs.versions.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = "ru.ngknn.nibby"
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.targetSdk
                .get()
                .toInt()
        versionCode = 2
        versionName = "1.0.0"
        testInstrumentationRunner = "ru.ngknn.nibby.NibbyTestRunner"
    }

    if (releaseSigningEnabled) {
        signingConfigs.create("production") {
            storeFile = file(releaseKeystore.get())
            storePassword = releaseStorePassword.get()
            keyAlias = releaseKeyAlias.get()
            keyPassword = releaseKeyPassword.get()
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (releaseSigningEnabled) signingConfig = signingConfigs.getByName("production")
        }
    }

    buildFeatures {
        compose = true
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

hilt {
    enableAggregatingTask = true
}

dependencies {
    implementation(project(":data"))
    implementation(project(":domain"))
    implementation(project(":presentation"))

    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.testing)
    kspAndroidTest(libs.hilt.compiler)

    constraints {
        androidTestImplementation(libs.androidx.test.espresso.core) {
            because("Compose UI Test требует совместимую с Android API 36.1 инициализацию ввода")
        }
    }
}
