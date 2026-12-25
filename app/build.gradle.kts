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
        // Only the version for people is given a plain name, see .github/version-name.sh.
        versionName = providers.gradleProperty("versionName").orNull ?: "${rootProject.file("version.txt").readText().trim()}.$versionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Test builds only. A fixed key lets a new build replace the old one without losing notes.
        getByName("debug") {
            storeFile = file("test-builds.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // What friends install. The key lies in the repository, locked with a password that only
        // GitHub's secret SIGNING_PASSWORD and its owner know. Losing it ends all updates.
        create("friends") {
            storeFile = file("friends.keystore")
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "notes"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".test"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "keep.pro")
            val trial = providers.gradleProperty("trial").isPresent
            signingConfig = signingConfigs.getByName(if (trial) "debug" else "friends")
            // Phones and tablets have ARM processors. A trial also runs on GitHub's virtual tablet.
            ndk.abiFilters += listOfNotNull("arm64-v8a", "armeabi-v7a", "x86_64".takeIf { trial })
        }
    }

    // Tables for encryption that no PDF uses.
    packaging.resources.excludes += "org/bouncycastle/pqc/**"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Used by the plain tests and the tablet tests alike.
    sourceSets {
        getByName("test").kotlin.directories += "src/sharedTest/java"
        getByName("androidTest").kotlin.directories += "src/sharedTest/java"
        // The layouts of earlier versions, to try updating from them.
        getByName("androidTest").assets.directories += "schemas"
    }

    testOptions {
        // Lets code that writes to Android's log run in the plain tests.
        unitTests.isReturnDefaultValues = true
        // The ink library runs on Android only, so screens and ink are tested on a virtual
        // tablet with the same size in dp as the Tab S9 FE.
        managedDevices {
            localDevices {
                create("tablet") {
                    device = "Pixel Tablet"
                    apiLevel = 34
                    systemImageSource = "aosp"
                }
                // A phone of ordinary width, without a pen.
                create("phone") {
                    device = "Pixel 5"
                    apiLevel = 34
                    systemImageSource = "aosp"
                }
            }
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
    implementation(libs.ink.authoring)
    implementation(libs.ink.brush)
    implementation(libs.ink.geometry)
    implementation(libs.ink.rendering)
    implementation(libs.ink.storage)
    implementation(libs.ink.strokes)
    implementation(libs.motion.prediction)
    implementation(libs.latex.renderer)
    implementation(libs.latex.fonts)
    implementation(libs.pdfbox.android)
    implementation(libs.digital.ink)
    implementation(libs.document.scanner)
    // Anki packs its decks with Zstandard. Android needs the @aar, tests on this computer the plain one.
    implementation(variantOf(libs.zstd) { artifactType("aar") })
    ksp(libs.room.compiler)

    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    // Android has this built in, but its copy for tests on a computer is empty.
    testImplementation(libs.json)
    testImplementation(libs.sqlite.bundled)
    testImplementation(libs.zstd)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
