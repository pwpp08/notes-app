import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.desktop)
}

/**
 * What the tablet's app and this one have in common, taken from there file by file, so that both
 * sync and count alike. None of it may need Android; the little it asks for is in src/main/kotlin/android.
 */
val shared by tasks.registering(Sync::class) {
    from("../app/src/main/java") {
        val here = "io/github/pwpp08/notes"
        include(
            listOf("ChangeLog", "Changes", "Db", "Files", "RowState", "Sync", "SyncServer").map { "$here/sync/$it.kt" } +
                listOf("Account", "AccountSession", "Backend", "Markdown", "RichText").map { "$here/ai/$it.kt" } +
                listOf("Library", "Ink", "Extras").map { "$here/data/$it.kt" } +
                listOf("Cards", "Study", "Fsrs").map { "$here/cards/$it.kt" } +
                listOf("NotesTheme", "Darkness").map { "$here/ui/theme/$it.kt" } + "$here/ui/page/Geometry.kt" + "$here/digital/Digital.kt",
        )
    }
    into(layout.buildDirectory.dir("shared/kotlin"))
}

/** The font, the icons, and the newest layout of the database, which the desktop makes its tables from. */
val assets by tasks.registering(Sync::class) {
    from("../app/src/main/res/font/space_grotesk.ttf")
    from("../app/src/main/res/drawable") {
        include("ic_*.xml")
        exclude("ic_launcher*")
        into("icons")
    }
    from("../app/schemas/io.github.pwpp08.notes.data.NotesDatabase") {
        val newest = file("../app/schemas/io.github.pwpp08.notes.data.NotesDatabase").listFiles().orEmpty().maxBy { it.nameWithoutExtension.toInt() }
        include(newest.name)
        rename { "layout.json" }
    }
    into(layout.buildDirectory.dir("shared/resources"))
}

kotlin {
    jvmToolchain(21)
    sourceSets.main { kotlin.srcDir(shared) }
    sourceSets.test { kotlin.srcDir("../app/src/sharedTest/java/io/github/pwpp08/notes/sync") }
}
sourceSets.main { resources.srcDir(assets) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.bundled)
    implementation(libs.json)
    implementation(libs.pdfbox.desktop)
    implementation(libs.latex.renderer)
    implementation(libs.latex.fonts)

    testImplementation(libs.junit)
    // The library that the tablet writes ink with. It has no version for Windows, so only the tests can use it.
    testImplementation(libs.ink.storage.jvm)
    testImplementation(libs.ink.strokes.jvm)
    testImplementation(libs.ink.brush.jvm)
    testImplementation(libs.ink.geometry.jvm)
}

compose.desktop.application {
    mainClass = "io.github.pwpp08.notes.desktop.MainKt"
    nativeDistributions {
        targetFormats(TargetFormat.Msi, TargetFormat.Dmg)
        packageName = "Notes"
        // Installers want three plain numbers, of which Windows allows up to 65535 in the last.
        packageVersion = "1.0.${providers.gradleProperty("buildNumber").orNull ?: "1"}"
        description = "Your handwritten notes on a computer"
        modules("java.net.http", "java.sql", "jdk.crypto.ec", "jdk.unsupported")
        windows {
            menu = true
            shortcut = true
            perUserInstall = true
            // Tells Windows that a newer version replaces this one. Never change it.
            upgradeUuid = "3f0a4f8e-3c1f-4b57-9a55-0c6b1e7f2d41"
            iconFile = file("icons/notes.ico")
        }
        macOS {
            bundleID = "io.github.pwpp08.notes.desktop"
            iconFile = file("icons/notes.icns")
        }
    }
}
