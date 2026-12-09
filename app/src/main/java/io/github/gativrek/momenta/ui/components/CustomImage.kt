package io.github.gativrek.momenta.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gativrek.momenta.App
import io.github.gativrek.momenta.R
import io.github.gativrek.momenta.data.images.CustomImages
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun customImages(): CustomImages = (LocalContext.current.applicationContext as App).container.customImages

/** The picture picked for [key], or null for none. */
@Composable
fun customImage(key: String): File? {
    val images by customImages().images.collectAsStateWithLifecycle()
    return images[key]
}

/** Opens the system photo picker (no storage permission needed) and keeps the pick as [key]'s picture. */
@Composable
fun rememberImagePicker(key: String): () -> Unit {
    val store = customImages()
    val scope = rememberCoroutineScope()
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) scope.launch { store.set(key, uri) }
        }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** A top-bar overflow menu with "Change picture" and, when there is one, "Remove picture". */
@Composable
fun PictureMenu(
    hasPicture: Boolean,
    onChange: () -> Unit,
    onRemove: () -> Unit,
    extra: @Composable (close: () -> Unit) -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.picture_change)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = {
                    open = false
                    onChange()
                },
            )
            if (hasPicture) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.picture_remove)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
                    onClick = {
                        open = false
                        onRemove()
                    },
                )
            }
            extra { open = false }
        }
    }
}
