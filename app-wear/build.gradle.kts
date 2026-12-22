import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

val spikeToken: String =
    Properties()
        .apply {
            val file = rootProject.file("local.properties")
            if (file.exists()) file.inputStream().use(::load)
        }.getProperty("foldcam.spikeToken", "")

android {
    namespace = "dev.foldcam.remote.wear"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "dev.foldcam.remote"
        minSdk = 30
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
    implementation(project(":core:media"))
    implementation(project(":core:transport"))
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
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
