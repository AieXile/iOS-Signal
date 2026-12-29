import java.net.URI
import com.android.build.api.artifact.SingleArtifact

plugins {
    id("com.android.application") version "9.5.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

val presetEndpoint = providers.gradleProperty("presetEndpoint")
    .orElse("https://www.aiexile.top/ios-status/v1/presets").get()
val endpoint = URI(presetEndpoint)
require(endpoint.scheme == "https" && endpoint.host != null && endpoint.userInfo == null &&
        endpoint.query == null && endpoint.fragment == null && endpoint.path.endsWith("/v1/presets")) {
    "presetEndpoint must be a public HTTPS URL ending in /v1/presets"
}

android {
    buildFeatures {
        buildConfig = true
        compose = true
    }
    namespace = "io.github.aiexile.iossignal"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.aiexile.iossignal"
        minSdk = 33
        targetSdk = 37
        buildConfigField("String", "PRESET_ENDPOINT", "\"$presetEndpoint\"")
        versionCode = 100
        versionName = "5.0.50"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    androidResources {
        additionalParameters.addAll(listOf("--no-resource-deduping", "--no-auto-version"))
    }

    packaging.jniLibs.useLegacyPackaging = false
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.13.0")
    implementation("top.yukonga.miuix.kmp:miuix-nav:0.9.5-rc06")
    implementation("io.github.kyant0:backdrop:2.0.2")
    implementation("io.github.kyant0:shapes:1.2.1")
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:ext-strikethrough:4.6.2")
}

val systemUi = providers.gradleProperty("systemUiApk")
val styleReference = providers.gradleProperty("styleReferenceApk")
val styleCheckSource = rootProject.layout.projectDirectory.file("tests/CheckStyle.java")
val sdkDirectory = androidComponents.sdkComponents.sdkDirectory

androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    val apkDirectory = variant.artifacts.get(SingleArtifact.APK)
    val apkLoader = variant.artifacts.getBuiltArtifactsLoader()
    val checkStatusResources = tasks.register<Exec>("checkStatusResources") {
        group = "verification"
        description = "Verify the status bar resources and LSPosed metadata in the debug APK."
        inputs.dir(apkDirectory)
        inputs.file(styleCheckSource)
        systemUi.orNull?.let { inputs.file(rootProject.file(it)) }
        styleReference.orNull?.let { inputs.file(rootProject.file(it)) }
        doFirst {
            val apk = apkLoader.load(apkDirectory.get())!!.elements.single().outputFile
            val windows = System.getProperty("os.name").startsWith("Windows")
            val aapt2 = sdkDirectory.get().file("build-tools/37.0.0/aapt2" + if (windows) ".exe" else "")
            val java = File(System.getProperty("java.home"), "bin/java" + if (windows) ".exe" else "")
            commandLine(java, styleCheckSource.asFile, aapt2.asFile, apk,
                systemUi.orNull?.let { rootProject.file(it).absolutePath }.orEmpty(),
                styleReference.orNull?.let { rootProject.file(it).absolutePath }.orEmpty())
        }
    }
    tasks.named("check") { dependsOn(checkStatusResources) }
}
