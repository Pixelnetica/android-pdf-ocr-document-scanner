package com.pixelnetica.easyscan.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val legacyNavigationBar = Color(0xFF121212)

internal data class AppChrome(
    val bar: Color,
    val onBar: Color,
    val invalidCrop: Color,
)

internal val LocalAppChrome = staticCompositionLocalOf<AppChrome> {
    error("App chrome requires EasyScanTheme")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun appTopBarColors() = LocalAppChrome.current.let { chrome ->
    TopAppBarDefaults.topAppBarColors(
        containerColor = chrome.bar,
        scrolledContainerColor = chrome.bar,
        navigationIconContentColor = chrome.onBar,
        titleContentColor = chrome.onBar,
        actionIconContentColor = chrome.onBar,
    )
}

@Composable
internal fun appBarIconButtonColors() = IconButtonDefaults.iconButtonColors(
    contentColor = LocalAppChrome.current.onBar,
    disabledContentColor = LocalAppChrome.current.onBar.copy(alpha = 0.38f),
)

@Composable
fun EasyScanTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useWallpaper = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = if (useWallpaper) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (darkTheme) BrandedDarkScheme else BrandedLightScheme
    }

    val chrome = if (useWallpaper) {
        AppChrome(colorScheme.surface, colorScheme.onSurface, colorScheme.error)
    } else if (darkTheme) {
        AppChrome(Color(0xFF121212), Color.White, Color(0xFFF2B8B5))
    } else {
        AppChrome(Color(0xFF616161), Color.White, Color(0xFFB3261E))
    }

    MaterialTheme(colorScheme = colorScheme, typography = Typography) {
        ThemeDiagnostics.onScheme?.let { observer ->
            val appliedScheme = MaterialTheme.colorScheme
            SideEffect { observer(appliedScheme) }
        }
        CompositionLocalProvider(LocalAppChrome provides chrome, content = content)
    }
}

/** Instrumentation can read the applied colors without keeping a history in the app. */
internal object ThemeDiagnostics {
    @Volatile var onScheme: ((ColorScheme) -> Unit)? = null
    @Volatile var onCropInvalidColor: ((Color) -> Unit)? = null
}
