import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
}

// Kunci rilis dan kata sandinya tinggal di luar repo. Tanpa berkas ini APK rilis dibiarkan tidak bertanda,
// jadi siapa pun tetap bisa membangun dari kode sumber.
val releaseSigning =
    file(
        System.getenv("RELEASE_SIGNING_PROPERTIES")
            ?: "${System.getProperty("user.home")}/.android-signing/release.properties",
    )

subprojects {
    plugins.withId("com.android.application") {
        if (!releaseSigning.isFile) return@withId
        val secret = Properties().apply { releaseSigning.inputStream().use(::load) }
        configure<ApplicationExtension> {
            val release =
                signingConfigs.create("release") {
                    storeFile = file(secret.getProperty("storeFile"))
                    storePassword = secret.getProperty("storePassword")
                    keyAlias = secret.getProperty("keyAlias")
                    keyPassword = secret.getProperty("keyPassword")
                    // v3 membolehkan kunci diganti kelak tanpa pengguna memasang ulang.
                    enableV3Signing = true
                }
            buildTypes.getByName("release").signingConfig = release
        }
    }
}
