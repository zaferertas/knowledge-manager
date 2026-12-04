package com.knowledgehub.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.knowledgehub.shared.AskResult
import com.knowledgehub.shared.Tag

@Composable
internal fun TagsScreen(state: HubState, model: HubViewModel) {
    val name = state.tagName
    var deleting by remember { mutableStateOf<Tag?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackButton(state, model)
            Heading("Manage tags")
            RequestStatus(state)
            OutlinedTextField(
                name, model::changeTagName, Modifier.fillMaxWidth(),
                label = { Text("Tag name") }, enabled = !state.busy, singleLine = true,
                supportingText = { Text("Up to 100 characters") },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = model::saveTag,
                    enabled = !state.busy && name.isNotBlank() && name.codePointCount(0, name.length) <= 100,
                ) {
                    Text(if (state.tagEditorId == null) "Create tag" else "Save tag name")
                }
                TextButton(onClick = { model.editTag(null) }, enabled = !state.busy && name.isNotEmpty()) {
                    Text("Clear tag form")
                }
                TextButton(onClick = model::refreshTags, enabled = !state.busy) { Text("Refresh tags") }
            }
        }
        if (state.tags.isEmpty() && !state.busy && state.error == null) item { Text("No tags yet.") }
        items(state.tags, key = Tag::id) { tag ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(tag.name, style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { model.editTag(tag) }, enabled = !state.busy) {
                            Text("Rename ${tag.name}")
                        }
                        TextButton(onClick = { deleting = tag }, enabled = !state.busy) {
                            Text("Delete ${tag.name}")
                        }
                    }
                }
            }
        }
    }
    deleting?.let { tag ->
        DeleteDialog("Delete tag “${tag.name}”?", { deleting = null }) {
            deleting = null
            model.removeTag(tag.id)
        }
    }
}

@Composable
internal fun AskScreen(state: HubState, model: HubViewModel) {
    val question = state.question
    ScreenColumn {
        BackButton(state, model)
        Heading("Ask your notes")
        OutlinedTextField(
            question, model::editQuestion, Modifier.fillMaxWidth(),
            label = { Text("Question") }, enabled = !state.busy, minLines = 3,
            supportingText = { Text("Up to 500 characters") },
        )
        Button(
            onClick = model::submitQuestion,
            enabled = !state.busy && question.isNotBlank() && question.codePointCount(0, question.length) <= 500,
        ) {
            Text("Ask")
        }
        RequestStatus(state, "Looking for an answer in your notes…")
        when (val answer = state.answer) {
            is AskResult.Answered -> {
                Heading("Answer")
                Text(answer.answer)
                Text("Sources", style = MaterialTheme.typography.titleMedium)
                answer.sources.forEach { source ->
                    TextButton(onClick = { model.openNote(source.noteId) }, enabled = !state.busy) {
                        Text("Open source: ${source.title}")
                    }
                    Text(source.excerpt)
                }
            }
            is AskResult.InsufficientEvidence -> Text("There isn’t enough evidence in your indexed notes.")
            null -> Unit
        }
    }
}
