import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Code without Android in it, for an iOS app to share later. The iOS target is only compiled, which keeps Android
// and Java out of commonMain; its platform functions in iosMain are untried until there is an iOS app.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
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
            api("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
            api("org.jetbrains.kotlinx:kotlinx-io-core:0.9.3")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
            implementation("io.github.pdvrieze.xmlutil:core:0.91.3")
            api("org.jetbrains.compose.runtime:runtime:1.11.1")
            api("org.jetbrains.compose.foundation:foundation:1.11.1")
            api("org.jetbrains.compose.material3:material3:1.9.0")
            api("org.jetbrains.compose.components:components-resources:1.11.1")
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.13.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // Screens rendered on the JVM to PNGs (make shot), with no emulator or device.
        androidUnitTest.dependencies {
            implementation("org.robolectric:robolectric:4.18.1")
            implementation("io.github.takahirom.roborazzi:roborazzi-compose:1.82.0")
            implementation("androidx.compose.ui:ui-test-junit4:1.11.1")
            implementation("androidx.compose.ui:ui-test-manifest:1.11.1")
        }
    }
}

compose.resources {
    packageOfResClass = "org.luckyobserver.getafterit.resources"
}

android {
    namespace = "org.luckyobserver.getafterit.shared"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// The screenshot "tests" (ui/Shots.kt) only draw, so they run alone, with -Pshots (make shot).
tasks.withType<Test>().configureEach {
    if (!project.hasProperty("shots")) filter.excludeTestsMatching("*.Shots")
    // Roborazzi only writes images when told to record.
    systemProperty("roborazzi.test.record", "true")
}
