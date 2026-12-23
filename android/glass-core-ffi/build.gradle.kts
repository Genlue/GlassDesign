import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.glassdesign.ffi"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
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
    api("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    testImplementation(libs.jna.jvm)
    testImplementation(libs.junit)
}

// Allow host JVM unit tests to load a locally built Rust `glass_ffi` cdylib (e.g. target/debug
// or target/agent-android/debug on Windows, or target/debug on Linux/macOS) via JNA.
val glassFfiLibraryDir = System.getenv("GLASS_FFI_LIBRARY_DIR")?.takeIf { it.isNotBlank() }
tasks.withType<Test>().configureEach {
    if (glassFfiLibraryDir != null) {
        systemProperty("jna.library.path", glassFfiLibraryDir)
        systemProperty("uniffi.component.glass_ffi.libraryOverride", glassFfiLibraryDir + "/" + if (org.gradle.internal.os.OperatingSystem.current().isWindows) "glass_ffi.dll" else if (org.gradle.internal.os.OperatingSystem.current().isMacOsX) "libglass_ffi.dylib" else "libglass_ffi.so")
    }
}
