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

dependencies {
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
}


// Package the standalone probe as an app asset after the NDK has built it.
// It is copied into filesDir at runtime; the test reports whether Android
// permits execve from that private writable location.
val porterProbeAssets = layout.buildDirectory.dir("generated/porterProbeAssets")
android.sourceSets.getByName("main").assets.srcDir(porterProbeAssets)

val copyPorterExecProbe = tasks.register<Copy>("copyPorterExecProbe") {
    dependsOn("externalNativeBuildDebug")
    from(fileTree(layout.buildDirectory.dir("intermediates/cxx/Debug")) {
        include("**/arm64-v8a/porter_exec_probe")
    })
    into(porterProbeAssets.map { it.dir("bin") })
    rename { "porter_exec_probe" }
    doLast {
        val packagedProbe = porterProbeAssets.get().file("bin/porter_exec_probe").asFile
        check(packagedProbe.isFile && packagedProbe.length() > 0L) {
            "Standalone ARM64 probe was not found in the NDK build output."
        }
    }
}

tasks.configureEach {
    if (name == "mergeDebugAssets") {
        dependsOn(copyPorterExecProbe)
    }
}
