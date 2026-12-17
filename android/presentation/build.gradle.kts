import kotlinx.kover.gradle.plugin.dsl.AggregationType
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kover)
}

android {
    namespace = "ru.ngknn.nibby.presentation"
    compileSdk =
        libs.versions.compileSdk
            .get()
            .toInt()

    defaultConfig {
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions.targetSdk =
        libs.versions.targetSdk
            .get()
            .toInt()

    val sharedScenarios = listOf("src/testShared/kotlin", "../domain/src/test/kotlin/ru/ngknn/nibby/domain/fixture")
    sourceSets["test"].java.srcDirs(sharedScenarios)
    sourceSets["androidTest"].java.srcDirs(sharedScenarios)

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

dependencies {
    implementation(libs.compose.adaptive)
    implementation(project(":domain"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.navigation.testing)
    androidTestImplementation(libs.compose.ui.test.junit4)

    constraints {
        androidTestImplementation(libs.androidx.test.espresso.core) {
            because("Compose UI Test требует совместимую с Android API 36.1 инициализацию ввода")
        }
    }
}

kover {
    reports {
        filters {
            includes {
                classes(
                    "ru.ngknn.nibby.presentation.*ViewModel*",
                    "ru.ngknn.nibby.presentation.flow.ReadFlowsKt*",
                    "ru.ngknn.nibby.presentation.*UiState*",
                    "ru.ngknn.nibby.presentation.stock.BarcodeState*",
                    "ru.ngknn.nibby.presentation.stock.PurchaseDraft*",
                    "ru.ngknn.nibby.presentation.stock.PurchaseValidation*",
                    "ru.ngknn.nibby.presentation.stock.PurchaseFormKt*",
                    "ru.ngknn.nibby.presentation.finance.FinanceRulesKt*",
                    "ru.ngknn.nibby.presentation.navigation.RoutesKt*",
                    "ru.ngknn.nibby.presentation.UiProblemsKt*",
                    "ru.ngknn.nibby.presentation.ui.theme.ThemeSelection*",
                )
            }
            excludes {
                classes("*_Factory*", "*_HiltModules*")
            }
        }
        verify {
            rule {
                minBound(60, CoverageUnit.LINE, AggregationType.COVERED_PERCENTAGE)
            }
        }
    }
}
