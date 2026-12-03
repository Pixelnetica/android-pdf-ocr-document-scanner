package com.pixelnetica.easyscan.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.pixelnetica.easyscan.R
import com.pixelnetica.easyscan.appSettingsDataStore
import com.pixelnetica.easyscan.resolvedAutoShotDelayMillis
import java.io.IOException
import kotlinx.coroutines.launch

@Composable
internal fun rememberEasyScanCamera(
    onLaunch: () -> Unit,
    onResult: (List<Uri>) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(remember { EasyScanCameraContract() }, onResult)
    var preparing by remember { mutableStateOf(false) }

    return openCamera@{
        if (preparing) return@openCamera
        preparing = true
        scope.launch {
            try {
                val delay = try {
                    context.appSettingsDataStore.updateData { it }.resolvedAutoShotDelayMillis()
                } catch (error: IOException) {
                    Toast.makeText(context, R.string.autoshot_delay_settings_unavailable, Toast.LENGTH_LONG).show()
                    return@launch
                }
                onLaunch()
                launcher.launch(delay)
            } finally {
                preparing = false
            }
        }
    }
}
