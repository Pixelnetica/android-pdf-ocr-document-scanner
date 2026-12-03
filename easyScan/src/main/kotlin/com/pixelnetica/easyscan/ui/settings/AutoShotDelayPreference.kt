package com.pixelnetica.easyscan.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import com.pixelnetica.easyscan.AppSettings
import com.pixelnetica.easyscan.AutoShotDelayFormat
import com.pixelnetica.easyscan.DEFAULT_AUTO_SHOT_DELAY_MILLIS
import com.pixelnetica.easyscan.R
import com.pixelnetica.easyscan.appSettingsDataStore
import com.pixelnetica.easyscan.resolvedAutoShotDelayMillis
import com.pixelnetica.easyscan.ui.TestTags
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun AutoShotDelayPreference(settings: AppSettings?) {
    val context = LocalContext.current
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val format = remember(locale) { AutoShotDelayFormat(locale) }
    val scope = rememberCoroutineScope()
    val current = format.format(settings?.resolvedAutoShotDelayMillis() ?: DEFAULT_AUTO_SHOT_DELAY_MILLIS)
    var input by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    SettingsValueRow(
        label = stringResource(R.string.autoshot_delay),
        value = stringResource(R.string.autoshot_delay_summary, current),
        modifier = Modifier.testTag(TestTags.SETTINGS_AUTO_SHOT_DELAY),
        enabled = settings != null,
        onClick = { input = current },
    )

    input?.let { value ->
        val millis = format.parse(value)
        val dismiss = {
            if (!saving) {
                input = null
                saveFailed = false
            }
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(R.string.autoshot_delay)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.autoshot_delay_explanation))
                    OutlinedTextField(
                        value = value,
                        onValueChange = {
                            input = it
                            saveFailed = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestTags.SETTINGS_AUTO_SHOT_DELAY_INPUT),
                        enabled = !saving,
                        label = { Text(stringResource(R.string.autoshot_delay_seconds)) },
                        supportingText = {
                            Text(stringResource(
                                if (saveFailed) R.string.autoshot_delay_settings_unavailable
                                else R.string.autoshot_delay_range,
                            ))
                        },
                        isError = millis == null || saveFailed,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss, enabled = !saving) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = millis != null && !saving,
                    onClick = {
                        val delay = millis ?: return@TextButton
                        saving = true
                        scope.launch {
                            try {
                                context.appSettingsDataStore.updateData {
                                    it.toBuilder().setAutoShotDelayMillis(delay).build()
                                }
                                input = null
                                saveFailed = false
                            } catch (error: IOException) {
                                saveFailed = true
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.settings_save))
                }
            },
        )
    }
}
