import org.gradle.api.DefaultTask

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ezequiel.porterstudio"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.ezequiel.porterstudio"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }
    }
    ndkVersion = "27.2.12479018"
}

val nativeProbeAssetsDir = layout.buildDirectory.dir("generated/nativeProbeAssets")
android.sourceSets.getByName("main").assets.srcDir(nativeProbeAssetsDir)

val copyNativeProbeToAssets = tasks.register("copyNativeProbeToAssets", DefaultTask::class.java) {
    dependsOn("externalNativeBuildDebug")
    doLast {
        val source = layout.buildDirectory.file("generated/nativeProbeBin/porter_native_probe").get().asFile
        check(source.isFile) {
            "Native probe binary was not generated at: ${source.absolutePath}. Check CMake output."
        }
        val destination = nativeProbeAssetsDir.get().file("porter_native_probe").asFile
        destination.parentFile.mkdirs()
        source.copyTo(destination, overwrite = true)
        check(destination.isFile && destination.length() > 0L) {
            "Native probe asset copy failed: ${destination.absolutePath}"
        }
        logger.lifecycle("PORTER_NATIVE_PROBE_PACKAGED: ${destination.absolutePath} (${destination.length()} bytes)")
    }
}

tasks.matching { it.name == "mergeDebugAssets" }.configureEach {
    dependsOn(copyNativeProbeToAssets)
}

dependencies {
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
}