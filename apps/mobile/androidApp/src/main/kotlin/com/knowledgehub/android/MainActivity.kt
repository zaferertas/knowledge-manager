package com.knowledgehub.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.knowledgehub.shared.createPersistentApi

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model = viewModel {
                val api = BuildConfig.API_ORIGIN.takeIf(String::isNotEmpty)?.let {
                    createPersistentApi(applicationContext, it, BuildConfig.WEB_ORIGIN)
                }
                HubViewModel(api)
            }
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                KnowledgeHub(model)
            }
        }
    }
}

@Composable
internal fun KnowledgeHub(model: HubViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    Scaffold(modifier = Modifier.fillMaxSize()) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding()) {
            if (state.account == null) {
                SignInScreen(state, model)
            } else {
                NavDisplay(
                    backStack = state.stack,
                    modifier = Modifier.weight(1f),
                    onBack = model::back,
                    entryProvider = entryProvider {
                        entry<Screen.Notes> { NotesScreen(state, model) }
                        entry<Screen.Detail> { DetailScreen(it.id, state, model) }
                        entry<Screen.Editor> { EditorScreen(it.id, state, model) }
                        entry<Screen.Tags> { TagsScreen(state, model) }
                        entry<Screen.Ask> { AskScreen(state, model) }
                    },
                )
            }
        }
    }
}

@Composable
internal fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun RequestStatus(state: HubState, loading: String = "Loading…") {
    if (state.busy) {
        Text(loading, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    state.error?.let {
        Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
internal fun BackButton(state: HubState, model: HubViewModel) {
    TextButton(onClick = model::back, enabled = !state.busy) { Text("Back") }
}

@Composable
private fun SignInScreen(state: HubState, model: HubViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var registering by remember { mutableStateOf(false) }
    ScreenColumn {
        Heading("Knowledge Hub")
        RequestStatus(state, if (state.restoring) "Restoring session…" else "Signing in…")
        if (state.restoring) {
            if (!state.busy) Button(onClick = model::restore) { Text("Retry session restore") }
        } else {
            Heading(if (registering) "Create account" else "Sign in")
            OutlinedTextField(
                email, { email = it }, Modifier.fillMaxWidth(),
                label = { Text("Email") }, singleLine = true, enabled = !state.busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            OutlinedTextField(
                password, { password = it }, Modifier.fillMaxWidth(),
                label = { Text("Password") }, singleLine = true, enabled = !state.busy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = if (registering) ({ Text("Use at least 12 characters.") }) else null,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        model.authenticate(email, password, registering)
                        password = ""
                    },
                    enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(),
                ) { Text(if (registering) "Register" else "Sign in") }
                TextButton(onClick = { registering = !registering }, enabled = !state.busy) {
                    Text(if (registering) "Use existing account" else "Create account")
                }
            }
        }
    }
}
