package io.github.gativrek.momenta.ui.screens.aura

import android.content.ActivityNotFoundException
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.gativrek.momenta.App
import io.github.gativrek.momenta.R
import io.github.gativrek.momenta.data.sync.PcSync
import io.github.gativrek.momenta.data.sync.PcSyncState

class PcSyncViewModel(
    val sync: PcSync,
) : ViewModel() {
    companion object {
        val Factory =
            viewModelFactory {
                initializer { PcSyncViewModel((this[APPLICATION_KEY] as App).container.pcSync) }
            }
    }
}

/** "Listening on your PC" on the Aura screen: says how it's going, and opens the folder choice. */
@Composable
fun PcSyncEntry(
    modifier: Modifier = Modifier,
    viewModel: PcSyncViewModel = viewModel(factory = PcSyncViewModel.Factory),
) {
    val state by viewModel.sync.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(OpenDocumentTree()) { it?.let(viewModel.sync::use) }
    Column(modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.pc_sync), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = statusText(state),
            style = MaterialTheme.typography.bodySmall,
            color =
                if (state == PcSyncState.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
    if (!open) return
    val isOff = state == PcSyncState.Off
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.pc_sync)) },
        text = { Text(stringResource(R.string.pc_sync_body)) },
        confirmButton = {
            TextButton(
                onClick = {
                    open = false
                    try {
                        pick.launch(null)
                    } catch (_: ActivityNotFoundException) {
                        // No folder picker on this device: nothing to turn on.
                    }
                },
            ) { Text(stringResource(if (isOff) R.string.pc_sync_pick else R.string.pc_sync_change)) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    open = false
                    if (!isOff) viewModel.sync.stop()
                },
            ) { Text(stringResource(if (isOff) R.string.action_close else R.string.pc_sync_stop)) }
        },
    )
}

@Composable
private fun statusText(state: PcSyncState): String =
    when (state) {
        PcSyncState.Off -> stringResource(R.string.pc_sync_off)
        PcSyncState.Failed -> stringResource(R.string.pc_sync_failed)
        is PcSyncState.On ->
            state.lastSync?.let {
                stringResource(
                    R.string.pc_sync_last,
                    DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                )
            } ?: stringResource(R.string.pc_sync_on)
    }
