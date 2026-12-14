import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The Pebble watch, a peripheral of the app: it may use only :shared, which keeps it to the peripheral interface.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    iosArm64()
    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared"))
        }
        androidMain.dependencies {
            implementation("io.rebble.pebblekit2:client:1.1.0")
            implementation("androidx.activity:activity-compose:1.13.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

android {
    namespace = "org.luckyobserver.getafterit.pebble"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
