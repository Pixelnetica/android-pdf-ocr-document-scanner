package com.pixelnetica.easyscan.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelnetica.easyscan.AppSettings
import com.pixelnetica.easyscan.BuildConfig
import com.pixelnetica.easyscan.EasyScanSettings
import com.pixelnetica.easyscan.R
import com.pixelnetica.easyscan.appSettingsDataStore
import com.pixelnetica.easyscan.ui.TestTags
import kotlinx.coroutines.launch

internal const val SETTINGS_ROUTE = "settings"
internal const val ABOUT_EASYSCAN_ROUTE = "aboutEasyScan"

@Composable
internal fun SettingsScreen(
    onBack: () -> Unit,
    onLanguages: () -> Unit,
    onAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val savedSettings by context.appSettingsDataStore.data.collectAsStateWithLifecycle<AppSettings?>(null)
    val defaults = EasyScanSettings.AppSettingsSerializer.defaultValue
    val settings = savedSettings ?: defaults
    val scope = rememberCoroutineScope()
    val languages by viewModel.languages.collectAsStateWithLifecycle("")
    var aboutMenuOpen by rememberSaveable { mutableStateOf(false) }
    var choice by rememberSaveable { mutableStateOf<SettingsChoice?>(null) }
    val themeOptions = stringArrayResource(R.array.settings_app_themes)
    val compressionOptions = stringArrayResource(R.array.settings_pdf_image_compression_levels)
    val theme = settings.appThemeValue.takeIf { it in themeOptions.indices } ?: defaults.appThemeValue
    val compression = settings.imageCompressionValue.takeIf { it in compressionOptions.indices }
        ?: defaults.imageCompressionValue

    fun update(change: AppSettings.Builder.() -> Unit) {
        scope.launch {
            context.appSettingsDataStore.updateData { it.toBuilder().apply(change).build() }
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.action_settings),
        onBack = onBack,
        actions = {
            IconButton(onClick = { aboutMenuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.settings_more_options))
            }
            DropdownMenu(expanded = aboutMenuOpen, onDismissRequest = { aboutMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_about_easyscan)) },
                    onClick = {
                        aboutMenuOpen = false
                        onAbout()
                    },
                )
            }
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .padding(insets)
                .fillMaxSize()
                .testTag(TestTags.SETTINGS_LIST)
                .verticalScroll(rememberScrollState()),
        ) {
            SettingsHeading(stringResource(R.string.settings_section_appearance))
            SettingsValueRow(
                label = stringResource(R.string.settings_change_app_theme),
                value = themeOptions[theme],
                modifier = Modifier.testTag(TestTags.SETTINGS_THEME),
                onClick = { choice = SettingsChoice.THEME },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_dynamic_colors),
                    checked = settings.dynamicColors,
                    tag = TestTags.SETTINGS_DYNAMIC_COLORS,
                    onCheckedChange = { checked -> update { setDynamicColors(checked) } },
                )
            }

            SettingsHeading(stringResource(R.string.settings_section_scanning_export))
            SettingsSwitchRow(
                label = stringResource(R.string.settings_auto_detect_orientation),
                checked = settings.autoDetectOrientation,
                tag = TestTags.SETTINGS_AUTO_ORIENTATION,
                onCheckedChange = { checked -> update { setAutoDetectOrientation(checked) } },
            )
            if (BuildConfig.DEBUG) {
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_show_pdf_hidden_text),
                    checked = settings.showPdfHiddenText,
                    tag = TestTags.SETTINGS_HIDDEN_TEXT,
                    onCheckedChange = { checked -> update { setShowPdfHiddenText(checked) } },
                )
            }
            SettingsValueRow(
                label = stringResource(R.string.settings_pdf_image_compression),
                value = compressionOptions[compression],
                modifier = Modifier.testTag(TestTags.SETTINGS_PDF_COMPRESSION),
                onClick = { choice = SettingsChoice.COMPRESSION },
            )
            SettingsValueRow(
                label = stringResource(R.string.btn_read_languages),
                value = languages,
                modifier = Modifier.testTag(TestTags.SETTINGS_LANGUAGES),
                onClick = onLanguages,
            )
            AutoShotDelayPreference(savedSettings)
        }
    }

    when (choice) {
        SettingsChoice.THEME -> SettingsChoiceDialog(
            title = stringResource(R.string.settings_change_app_theme),
            options = themeOptions,
            selected = theme,
            onDismiss = { choice = null },
            onSelect = { index ->
                choice = null
                update { setAppThemeValue(index) }
            },
        )

        SettingsChoice.COMPRESSION -> SettingsChoiceDialog(
            title = stringResource(R.string.settings_pdf_image_compression),
            options = compressionOptions,
            selected = compression,
            onDismiss = { choice = null },
            onSelect = { index ->
                choice = null
                update { setImageCompressionValue(index) }
            },
        )

        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.NAV_BACK)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        content = content,
    )
}

@Composable
private fun SettingsHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
internal fun SettingsValueRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = if (value.isEmpty()) null else { { Text(value) } },
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .testTag(tag)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun SettingsChoiceDialog(
    title: String,
    options: Array<String>,
    selected: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                options.forEachIndexed { index, option ->
                    ListItem(
                        headlineContent = { Text(option) },
                        leadingContent = { RadioButton(selected = index == selected, onClick = null) },
                        modifier = Modifier.selectable(selected = index == selected, role = Role.RadioButton) {
                            onSelect(index)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

private enum class SettingsChoice { THEME, COMPRESSION }
