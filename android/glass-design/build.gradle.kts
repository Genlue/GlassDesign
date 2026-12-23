import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.glassdesign"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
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
    api(project(":glass-core-ffi"))
    api(libs.kyant.backdrop)
    api(libs.kyant.capsule)

    implementation(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material3.windowSize)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.window)

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")

    testImplementation(libs.junit)
    testImplementation(libs.jna.jvm)
}

val glassFfiLibraryDir = System.getenv("GLASS_FFI_LIBRARY_DIR")?.takeIf { it.isNotBlank() }
tasks.withType<Test>().configureEach {
    if (glassFfiLibraryDir != null) {
        systemProperty("jna.library.path", glassFfiLibraryDir)
        systemProperty("uniffi.component.glass_ffi.libraryOverride", glassFfiLibraryDir + "/" + if (org.gradle.internal.os.OperatingSystem.current().isWindows) "glass_ffi.dll" else if (org.gradle.internal.os.OperatingSystem.current().isMacOsX) "libglass_ffi.dylib" else "libglass_ffi.so")
    }
}
