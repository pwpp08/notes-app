package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** Manage layers for the open document: select active layer, show/hide, lock, add, or remove. */
@Composable
fun LayersDialog(editor: PageEditor, onClose: () -> Unit) {
    val store = editor.layers
    // Subscribe to revision so toggling visibility/lock updates immediately.
    @Suppress("UNUSED_VARIABLE")
    val tick = store.revision
    var newName by remember { mutableStateOf("") }

    NotesDialog(tr("Layers"), onClose) {
        Txt(
            tr("New ink and items go onto the selected layer."),
            style = NotesType.caption,
            color = colors.ink3,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (layer in store.layers.asReversed()) {
                val active = layer.id == store.activeLayerId
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clip(NotesShapes.button)
                        .background(if (active) colors.panel else colors.surface)
                        .border(if (active) 1.5.dp else 1.dp, if (active) colors.ink2 else colors.line, NotesShapes.button)
                        .clickable(role = Role.RadioButton) { store.selectLayer(layer.id) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .semantics { selected = active },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Txt(
                        layer.name,
                        Modifier.weight(1f),
                        color = if (layer.visible) colors.ink else colors.ink3,
                    )
                    Box(
                        Modifier.size(36.dp).clip(NotesShapes.button).clickable(role = Role.Button) {
                            store.toggleVisible(layer.id)
                            editor.redrawLayers()
                        }.semantics {
                            contentDescription = if (layer.visible) tr("Hide {0}", layer.name) else tr("Show {0}", layer.name)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (layer.visible) R.drawable.ic_eye else R.drawable.ic_eye_off,
                            tint = if (layer.visible) colors.ink else colors.ink3,
                            size = 18.dp,
                        )
                    }
                    Box(
                        Modifier.size(36.dp).clip(NotesShapes.button).clickable(role = Role.Button) {
                            store.toggleLocked(layer.id)
                        }.semantics {
                            contentDescription = if (layer.locked) tr("Unlock {0}", layer.name) else tr("Lock {0}", layer.name)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (layer.locked) R.drawable.ic_pin else R.drawable.ic_pin_off,
                            tint = if (layer.locked) colors.orange else colors.ink3,
                            size = 18.dp,
                        )
                    }
                    if (layer.id != DocLayer.BASE_ID) {
                        Box(
                            Modifier.size(36.dp).clip(NotesShapes.button).clickable(role = Role.Button) {
                                store.removeLayer(layer.id)
                                editor.redrawLayers()
                            }.semantics { contentDescription = tr("Remove {0}", layer.name) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(R.drawable.ic_trash_2, tint = colors.red, size = 18.dp)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                Field(tr("New layer"), newName, tr("Layer name")) { newName = it }
            }
            Button(tr("Add"), {
                store.addLayer(newName)
                newName = ""
                editor.redrawLayers()
            }, icon = R.drawable.ic_plus)
        }
    }
}
