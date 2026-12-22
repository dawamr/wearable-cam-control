import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val spikeToken: String =
    Properties()
        .apply {
            val file = rootProject.file("local.properties")
            if (file.exists()) file.inputStream().use(::load)
        }.getProperty("foldcam.spikeToken", "")

android {
    namespace = "dev.foldcam.remote"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "dev.foldcam.remote"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.1"
        buildConfigField("String", "SPIKE_TOKEN", "\"$spikeToken\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared:protocol"))
    implementation(project(":shared:design"))
    implementation(project(":core:camera"))
    implementation(project(":core:media"))
    implementation(project(":core:transport"))
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.61 belum membawa pembaca metadata Kotlin 2.5.
    ksp(libs.kotlin.metadata)
    annotationProcessor(libs.kotlin.metadata)
    testImplementation(libs.junit4)
    testImplementation(libs.coroutines.test)
}

// Kode spike akan dibuang, jadi tidak dilint.
ktlint {
    filter { exclude { "/spike/" in it.file.invariantSeparatorsPath } }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach { exclude("**/spike/**") }
