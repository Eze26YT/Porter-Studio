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
        versionCode = 10
        versionName = "0.3.7"
        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DPORTER_PROBE_JNILIBS_DIR=" + layout.buildDirectory.dir("generated/porterProbeJniLibs").get().asFile.absolutePath)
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
    signingConfigs {
        create("porterDebug") {
            storeFile = file("porter-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("porterDebug")
        }
    }
    ndkVersion = "27.2.12479018"
    androidResources {
        noCompress += listOf("xz", "zip")
    }
}

dependencies {
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
}

// CMake generates the standalone test payload in the standard jniLibs layout.
val porterProbeJniLibs = layout.buildDirectory.dir("generated/porterProbeJniLibs")
android.sourceSets.getByName("main").jniLibs.srcDir(porterProbeJniLibs)

tasks.configureEach {
    if (name == "mergeDebugJniLibFolders") {
        dependsOn("externalNativeBuildDebug")
    }
}
