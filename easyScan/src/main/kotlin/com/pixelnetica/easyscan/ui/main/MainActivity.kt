package com.pixelnetica.easyscan.ui.main

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.FloatingWindow
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pixelnetica.easyscan.AppSettings
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.EasyScanSettings
import com.pixelnetica.easyscan.R
import com.pixelnetica.easyscan.appSettingsDataStore
import com.pixelnetica.easyscan.data.EasyScanRepository
import com.pixelnetica.easyscan.data.ShareResult
import com.pixelnetica.easyscan.ui.theme.EasyScanTheme
import com.pixelnetica.easyscan.ui.theme.LocalAppChrome
import com.pixelnetica.easyscan.ui.theme.legacyNavigationBar
import com.pixelnetica.support.Tag
import com.pixelnetica.support.collectOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var repository: EasyScanRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // Define application settings
            val initialSettings = remember {
                // Load initial settings in blocking to avoid screen blinking
                runBlocking {
                    appSettingsDataStore.data.catch {
                        emit(EasyScanSettings.AppSettingsSerializer.defaultValue)
                    }.first()
                }
            }
            val appSettings by appSettingsDataStore.data.collectAsStateWithLifecycle(initialSettings)
            val darkTheme = when (appSettings.appTheme) {
                AppSettings.AppTheme.LIGHT -> false
                AppSettings.AppTheme.DARK -> true
                else -> isSystemInDarkTheme()
            }
            val dynamicColors = appSettings.dynamicColors

            EasyScanTheme(
                darkTheme = darkTheme,
                dynamicColor = dynamicColors
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                    ,
                ) {
                    val navController = rememberNavController()
                    AppSystemBars(navController)
                    MainNavigation(navController)
                }
            }
        }

        // Lookup for share
        repository.queryShareResult().collectOnLifecycle(this, action = ::shareFiles)
    }

    @Composable
    private fun AppSystemBars(navController: NavHostController) {
        val entry by navController.currentBackStackEntryAsState()
        // Dialogs dim the screen below them without replacing its toolbar or canvas.
        val route = if (entry?.destination is FloatingWindow) {
            navController.previousBackStackEntry?.destination?.route
        } else {
            entry?.destination?.route
        }
        val hasLowerToolbar = route == "pageSlider/{startPageId}" || route == "pageCutout/{cropPageId}"
        val hasAppToolbar = hasLowerToolbar || route == "pageList" || route == null
        val toolbar = LocalAppChrome.current.bar
        val scheme = MaterialTheme.colorScheme
        val statusBackdrop = if (hasAppToolbar) toolbar else scheme.surface
        val navigationBackdrop = if (hasLowerToolbar) toolbar else scheme.background
        SideEffect { applyBarAppearance(statusBackdrop, navigationBackdrop) }
    }

    @Suppress("DEPRECATION")
    private fun applyBarAppearance(statusBackdrop: Color, navigationBackdrop: Color) {
        // The crossover where black and white icons have equal contrast.
        val darkIconThreshold = 0.18f
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = statusBackdrop.luminance() > darkIconThreshold
            isAppearanceLightNavigationBars =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    navigationBackdrop.luminance() > darkIconThreshold
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        } else {
            window.navigationBarColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Color.Transparent.toArgb()
            } else {
                legacyNavigationBar.toArgb()
            }
        }
    }

    private fun shareFiles(share: ShareResult) {
        val (mimeType, files) = share

        // See Manifest
        val authority = "$packageName.share.fileprovider"
        val uriList = files.map { FileProvider.getUriForFile(this, authority, it) }

        // Prepare intent
        val shareIntent = when {
            uriList.size == 1 -> Intent(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_STREAM, uriList.first())
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            uriList.size > 1 -> Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Parcelable>(uriList))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            else -> return
        }

        shareIntent.type = mimeType

        // Get selected application
        val chooserIntent = Intent.createChooser(shareIntent, getString(R.string.share_pages_title))

        // Why don't working?
        chooserIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Workaround
        val resolveList =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
                packageManager.queryIntentActivities(
                    chooserIntent,
                    PackageManager.MATCH_DEFAULT_ONLY,
                )
            else
                packageManager.queryIntentActivities(
                    chooserIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )

        for (resolve in resolveList) {
            val packageName = resolve.activityInfo.packageName
            for (shareUri in uriList) {
                grantUriPermission(
                    packageName,
                    shareUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        startActivity(chooserIntent)
    }

    companion object : Tag by AppTagger("MainActivity")
}
