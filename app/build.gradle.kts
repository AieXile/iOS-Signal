import com.android.build.api.artifact.SingleArtifact

plugins {
    id("com.android.application") version "9.5.0"
}

android {
    namespace = "cn.aiexile.iossignal"
    compileSdk {
        version = release(37) { minorApiLevel = 0 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "cn.aiexile.iossignal"
        minSdk = 33
        targetSdk = 37
        versionCode = 39
        versionName = "4.1.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        additionalParameters.addAll(listOf("--no-resource-deduping", "--no-auto-version"))
    }

    packaging.jniLibs.useLegacyPackaging = false
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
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
