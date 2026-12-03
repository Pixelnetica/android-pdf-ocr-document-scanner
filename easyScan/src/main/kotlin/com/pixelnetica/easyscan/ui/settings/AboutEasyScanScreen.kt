package com.pixelnetica.easyscan.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.pixelnetica.composable.htmlToAnnotatedString
import com.pixelnetica.easyscan.BuildConfig
import com.pixelnetica.easyscan.R
import com.pixelnetica.scanning.ScanningSdkLibrary

@Composable
internal fun AboutEasyScanScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val textColor = MaterialTheme.colorScheme.onBackground
    val accentColor = MaterialTheme.colorScheme.primary
    val aboutMessage = stringResource(R.string.about_message)
    val annotatedMessage = remember(context, textColor, accentColor, aboutMessage) {
        val packageName = context.applicationContext.packageName
        val packageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0))
            } else {
                context.packageManager.getPackageInfo(
                    packageName, 0
                )
            }
        }
        // "3.2.0 (1234) [a1b2c3d]" - the SemVer this build ships, then the
        // build number, which is the repository commit count stamped in as
        // versionCode, then the source commit. All three are wanted in a bug
        // report: the version says which release, the build number says which
        // build of it, and the hash names the exact source.
        val appVersionText = packageInfo.getOrNull()?.let { info ->
            val name = info.versionName.orEmpty()
            val build = PackageInfoCompat.getLongVersionCode(info)
            if (name.isEmpty()) "" else "$name ($build) [${BuildConfig.GIT_HASH}]"
        }.orEmpty()

        // The SDK reports its own build the same way, and it is a separate
        // number: the app and the scanning engine it embeds are released on
        // different schedules, so a scanning defect is located by the SDK row
        // and an app defect by the app row. Reading the version needs no
        // licence and does not load the native library.
        val sdkVersionText = ScanningSdkLibrary.versionInfo.toString()

        aboutMessage.htmlToAnnotatedString(
            defaultStyle = SpanStyle(
                color = textColor,
            ),
            urlStyle = SpanStyle(
                color = accentColor,
                textDecoration = TextDecoration.Underline
            ),
            packageName,
            appVersionText,
            sdkVersionText,
        )
    }


    SettingsScaffold(title = stringResource(R.string.settings_about_easyscan), onBack = onBack) { insets ->
        Text(
            text = annotatedMessage,
            modifier = Modifier
                .padding(insets)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
