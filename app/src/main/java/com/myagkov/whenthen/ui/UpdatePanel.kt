package com.myagkov.whenthen.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.event.Release
import com.myagkov.whenthen.event.UpdateState
import com.myagkov.whenthen.event.Updates

/** [compact] – на головному екрані: видно лише тоді, коли є що оновлювати. */
@Composable
fun UpdatePanel(version: String, compact: Boolean) {
    val context = LocalContext.current
    val state = Updates.state
    if (compact && (state is UpdateState.Idle || state is UpdateState.Checking ||
            state is UpdateState.Latest || (state is UpdateState.Failed && !state.installing))
    ) return

    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state) {
                is UpdateState.Available -> {
                    Text("Є нова версія: ${state.release.title}", style = MaterialTheme.typography.titleMedium)
                    if (state.release.notes.isNotEmpty()) Hint(state.release.notes)
                    Button(onClick = { start(context, state.release) }) {
                        Text("Оновити · ${(state.release.size / 1_000_000).coerceAtLeast(1)} МБ")
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Завантажую ${state.release.title}: ${state.percent}%", style = MaterialTheme.typography.bodyLarge)
                    LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.Installing -> {
                    Text("Встановлюю…", style = MaterialTheme.typography.bodyLarge)
                    Hint("Застосунок закриється сам. Правила залишаться.")
                }
                else -> {
                    Text("Версія $version", style = MaterialTheme.typography.bodyLarge)
                    when (state) {
                        is UpdateState.Latest -> Hint("Це найновіша версія.")
                        is UpdateState.Failed -> Hint(state.message)
                        else -> Unit
                    }
                    OutlinedButton(
                        onClick = { Updates.check(context) },
                        enabled = state !is UpdateState.Checking,
                    ) { Text(if (state is UpdateState.Checking) "Перевіряю…" else "Перевірити оновлення") }
                }
            }
        }
    }
}

private fun start(context: Context, release: Release) {
    if (context.packageManager.canRequestPackageInstalls()) {
        Updates.install(context, release)
        return
    }
    Toast.makeText(context, "Дозвольте WhenThen встановлювати застосунки й поверніться сюди", Toast.LENGTH_LONG).show()
    context.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
    )
}
