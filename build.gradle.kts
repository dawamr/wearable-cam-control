import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

// Satu-satunya sumber versi: version.properties di akar repo.
val versionProps = Properties().apply {
    val f = rootProject.file("version.properties")
    require(f.isFile) { "version.properties tidak ada di akar repo" }
    f.inputStream().use(::load)
}
val versionRaw = versionProps.getProperty("VERSION")
    ?: throw GradleException("version.properties: VERSION tidak ditemukan")
val versionMatch = Regex("(\\d+)\\.(\\d+)\\.(\\d+)").matchEntire(versionRaw)
    ?: throw GradleException("version.properties: VERSION harus berbentuk MAYOR.MINOR.PATCH (mis. 0.1.0), dapat: $versionRaw")
val (vMajor, vMinor, vPatch) = versionMatch.destructured
val appVersionName = versionRaw
// Play menolak versionCode yang sama dalam satu aplikasi, jadi HP dan jam
// dibedakan: HP memakai kelipatan 10, jam ditambah 1 (0.1.0 -> 1000 dan 1001).
val appVersionCode = (vMajor.toInt() * 10000 + vMinor.toInt() * 100 + vPatch.toInt()) * 10
val wearVersionCode = appVersionCode + 1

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
        configure<ApplicationExtension> {
            defaultConfig {
                versionName = appVersionName
                // Jam memakai versionCode +1 agar Play menerima keduanya
                // dalam satu aplikasi (lihat :app-wear di settings.gradle.kts).
                versionCode = if (project.name == "app-wear") wearVersionCode else appVersionCode
            }
        }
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
