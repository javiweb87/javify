package com.javi.javify.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.javi.javify.BuildConfig

@Composable
fun UpdateDialog(
    state: UpdateState,
    onUpdate: (ReleaseInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        UpdateState.Idle -> Unit

        is UpdateState.Available -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Nueva versión ${state.release.versionName}") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        "Tienes la ${BuildConfig.VERSION_NAME}.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (state.release.notes.isNotBlank()) {
                        Text(
                            state.release.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onUpdate(state.release) }) { Text("Actualizar") }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("Más tarde") }
            },
        )

        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Descargando ${state.release.versionName}…") },
            text = {
                val p = state.progress
                if (p == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {},
        )

        is UpdateState.Error -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Actualización") },
            text = { Text(state.message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Vale") } },
        )
    }
}
