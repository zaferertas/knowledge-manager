package com.knowledgehub.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.knowledgehub.shared.IndexingStatus
import com.knowledgehub.shared.Tag

@Composable
internal fun NotesScreen(state: HubState, model: HubViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Heading("Notes")
            Text(state.account?.email.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { model.openEditor(null) }, enabled = !state.busy) { Text("New note") }
                OutlinedButton(onClick = model::openAsk, enabled = !state.busy) { Text("Ask your notes") }
                TextButton(onClick = model::openTags, enabled = !state.busy) { Text("Manage tags") }
                TextButton(onClick = model::logout, enabled = !state.busy) { Text("Sign out") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagFilter(state, model::filter)
                TextButton(onClick = model::refreshNotes, enabled = !state.busy) { Text("Refresh notes") }
            }
            RequestStatus(state)
        }
        if (state.notes.isEmpty() && !state.busy && state.error == null) {
            item { Text(if (state.tagFilter == null) "No notes yet." else "No notes match this tag.") }
        }
        items(state.notes, key = { it.id }) { note ->
            Card(
                Modifier.fillMaxWidth().clickable(
                    enabled = !state.busy, role = Role.Button, onClickLabel = "Open note",
                ) { model.openNote(note.id) },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(note.title, style = MaterialTheme.typography.titleMedium)
                    if (note.body.isNotBlank()) Text(note.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(indexingLabel(note.indexingStatus), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (state.nextOffset != null) {
            item {
                OutlinedButton(onClick = model::loadMore, enabled = !state.busy) { Text("Load more") }
            }
        }
    }
}

@Composable
private fun TagFilter(state: HubState, filter: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        val label = state.tags.firstOrNull { it.id == state.tagFilter }?.name ?: "All tags"
        OutlinedButton(onClick = { expanded = true }, enabled = !state.busy) { Text(label) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("All tags") }, onClick = {
                expanded = false
                filter(null)
            })
            state.tags.forEach { tag ->
                DropdownMenuItem(text = { Text(tag.name) }, onClick = {
                    expanded = false
                    filter(tag.id)
                })
            }
        }
    }
}

@Composable
internal fun DetailScreen(id: String, state: HubState, model: HubViewModel) {
    var deleting by remember { mutableStateOf(false) }
    var assigning by remember { mutableStateOf(false) }
    val note = state.detail?.takeIf { it.id == id }
    ScreenColumn {
        BackButton(state, model)
        RequestStatus(state)
        if (note == null) {
            if (!state.busy) Button(onClick = { model.refreshDetail(id) }) { Text("Retry loading note") }
            return@ScreenColumn
        }
        Heading(note.title)
        Text(indexingLabel(note.indexingStatus))
        Text("Updated ${note.updatedAt.take(10)} · Created ${note.createdAt.take(10)}",
            style = MaterialTheme.typography.bodySmall)
        Text(note.body)
        val tags = state.tags.filter { it.id in note.tagIds }
        Text(if (tags.isEmpty()) "No tags" else tags.joinToString { it.name })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { model.openEditor(note) }, enabled = !state.busy) { Text("Edit note") }
            OutlinedButton(onClick = { assigning = true }, enabled = !state.busy) { Text("Assign tags") }
            TextButton(onClick = { model.refreshDetail(id) }, enabled = !state.busy) { Text("Refresh status") }
            if (note.indexingStatus != IndexingStatus.Pending) {
                TextButton(onClick = { model.reindex(id) }, enabled = !state.busy) {
                    Text(if (note.indexingStatus == IndexingStatus.Failed) "Retry indexing" else "Reindex note")
                }
            }
            TextButton(onClick = { deleting = true }, enabled = !state.busy) { Text("Delete note") }
        }
    }
    if (note != null && assigning) {
        AssignTagsDialog(state.tags, note.tagIds.toSet(), { assigning = false }) {
            assigning = false
            model.assign(id, it.toList())
        }
    }
    if (deleting) {
        DeleteDialog("Delete this note?", { deleting = false }) {
            deleting = false
            model.delete(id)
        }
    }
}

@Composable
private fun AssignTagsDialog(tags: List<Tag>, initial: Set<String>, dismiss: () -> Unit, save: (Set<String>) -> Unit) {
    var selected by remember { mutableStateOf(initial.intersect(tags.map(Tag::id).toSet())) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Assign tags") },
        text = {
            LazyColumn {
                if (tags.isEmpty()) item { Text("Create tags from Manage tags on the Notes screen.") }
                items(tags, key = Tag::id) { tag ->
                    val checked = tag.id in selected
                    Row(
                        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                            selected = if (it) selected + tag.id else selected - tag.id
                        }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Text(tag.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(selected) }) { Text("Save tags") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun EditorScreen(id: String?, state: HubState, model: HubViewModel) {
    val draft = state.draft
    val valid = draft.title.isNotBlank() && draft.title.codePointCount(0, draft.title.length) <= 200 &&
        draft.body.codePointCount(0, draft.body.length) <= 5000
    ScreenColumn {
        BackButton(state, model)
        Heading(if (id == null) "New note" else "Edit note")
        RequestStatus(state, "Saving note…")
        OutlinedTextField(
            draft.title, { model.editDraft(draft.copy(title = it)) }, Modifier.fillMaxWidth(),
            label = { Text("Title") }, singleLine = true, enabled = !state.busy,
            supportingText = { Text("Required, up to 200 characters") },
        )
        OutlinedTextField(
            draft.body, { model.editDraft(draft.copy(body = it)) }, Modifier.fillMaxWidth(),
            label = { Text("Body") }, minLines = 6, enabled = !state.busy,
            supportingText = { Text("Up to 5,000 characters") },
        )
        Button(onClick = { model.saveNote(id) }, enabled = valid && !state.busy) { Text("Save note") }
    }
}

@Composable
internal fun DeleteDialog(title: String, dismiss: () -> Unit, delete: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = delete) { Text("Delete") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}

private fun indexingLabel(status: IndexingStatus) = when (status) {
    IndexingStatus.Pending -> "Indexing pending"
    IndexingStatus.Ready -> "Ready for Ask"
    IndexingStatus.Failed -> "Indexing failed"
}
