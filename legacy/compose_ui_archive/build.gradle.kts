import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application") version "9.4.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
}

android {
    namespace = "dev.dsh.vivomotor"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "dev.dsh.vivomotor"
        minSdk = 31
        targetSdk = 36
        versionCode = 18
        versionName = "1.4.0"
    }

    signingConfigs {
        create("vivomotor") {
            storeFile = file("tools/vivomotor.jks")
            storePassword = "android"
            keyAlias = "vivomotor"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("vivomotor")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("vivomotor")
        }
    }

    buildFeatures {
        compose = true
    }
    lint {
        // Offline build cache does not include the desktop lint helper transitives; lint is
        // not part of the APK pipeline here.
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    // Hooks are compiled separately against hidden-API compile stubs (see build.ps1) and
    // supplied as a jar, so the shims never get packaged into the APK.
    implementation(files("libs/vivomotor-hook.jar"))

    implementation(files("libs/libxposed-api-102.0.0.jar"))
    implementation(files("libs/libxposed-service-102.0.0.jar"))
    implementation(files("libs/libxposed-interface-102.0.0.jar"))
    compileOnly(files("libs/annotation-jvm-1.10.0.jar"))

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.activity:activity-compose:1.13.0")

    // COUI-Kit (ColorOS 17-style components for Jetpack Compose).
    implementation("io.github.itoseo:coui:17.0.2")
    implementation("io.github.itoseo:coui-icons:17.0.2")
}
