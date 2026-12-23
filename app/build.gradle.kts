plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Checked in, so that later versions can be tested against today's database.
room3 {
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "io.github.pwpp08.notes"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.pwpp08.notes"
        minSdk = 29
        targetSdk = 36
        // The build server passes its run number, so every test build installs over the last one.
        versionCode = providers.gradleProperty("buildNumber").orNull?.toInt() ?: 1
        versionName = "0.1.$versionCode"
    }

    signingConfigs {
        // Test builds only. A fixed key lets a new build replace the old one without losing notes.
        // The key for friends is made in step 10 and must never be committed.
        getByName("debug") {
            storeFile = file("test-builds.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".test"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
            it.outputs.dir(layout.buildDirectory.dir("screenshots"))
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.framework)
    ksp(libs.room.compiler)

    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
