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
        externalNativeBuild {
            cmake {
                arguments += listOf("-DPORTER_PROBE_ASSET_DIR=" + layout.buildDirectory.dir("generated/porterProbeAssets/bin").get().asFile.absolutePath)
            }
        }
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

dependencies {
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
}


// CMake copies the standalone probe directly into this generated asset directory.
// This avoids guessing AGP internal CMake output paths.
val porterProbeAssets = layout.buildDirectory.dir("generated/porterProbeAssets")
android.sourceSets.getByName("main").assets.srcDir(porterProbeAssets)

tasks.configureEach {
    if (name == "mergeDebugAssets") {
        dependsOn("externalNativeBuildDebug")
    }
}
