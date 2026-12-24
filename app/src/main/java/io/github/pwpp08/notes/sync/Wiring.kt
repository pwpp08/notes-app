package io.github.pwpp08.notes.sync

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.WidgetStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.io.File

/** Sync for the app's own database and files. */
fun syncWith(
    session: Session,
    database: NotesDatabase,
    ink: InkStore,
    widgets: WidgetStore,
    root: File,
    server: SyncServer = SupabaseServer(session),
): Sync = Sync(
    tables = RoomTables(database),
    session = session,
    server = server,
    root = root,
    settle = {
        ink.finishWriting()
        widgets.finishWriting()
    },
    onArrived = { altered, deleted ->
        if (altered.any { it in setOf("spaces", "folders", "docs") }) database.library().repair(deleted)
        if (altered.any { it in setOf("pages", "strokes", "items") }) ink.changedElsewhere()
        if (altered.any { it in setOf("widgets", "todos") }) widgets.changedElsewhere()
    },
)

/** Says when anything that syncs was written. */
fun NotesDatabase.edits(): Flow<Unit> = flow {
    val names = RoomTables(this@edits).read { it.syncedTables() }.map { it.name }.toTypedArray()
    emitAll(invalidationTracker.createFlow(*names, emitInitialState = false).map { })
}

/** Whether the app is on screen. */
fun Application.onScreen(): StateFlow<Boolean> {
    val shown = MutableStateFlow(false)
    registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        private var started = 0
        override fun onActivityStarted(activity: Activity) {
            started++
            shown.value = true
        }

        override fun onActivityStopped(activity: Activity) {
            started--
            shown.value = started > 0
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    })
    return shown
}
