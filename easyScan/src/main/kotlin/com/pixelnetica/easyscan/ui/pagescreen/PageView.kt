package com.pixelnetica.easyscan.ui.pagescreen

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelnetica.design.image.defaultZoomImageParams
import com.pixelnetica.easyscan.BuildConfig
import com.pixelnetica.easyscan.R
import com.pixelnetica.image.ScaleToFit
import com.pixelnetica.image.ShowImage
import com.pixelnetica.image.ZoomBox
import com.pixelnetica.image.rememberEnableScale
import com.pixelnetica.image.rememberZoomState
import com.pixelnetica.support.WaitingOverlay
import kotlinx.coroutines.flow.filterNotNull

internal data class PreviewViewport(
    val source: CropPreviewState.Source,
    val imageSize: Size,
    val extent: Size,
    val scale: Float,
    val offset: Offset,
)

internal object PreviewDrawProbe {
    @Volatile
    var onDraw: ((PreviewViewport) -> Unit)? = null
}

@Composable
fun PageView(
    modifier: Modifier,
    pagerOrientation: Orientation,
    pageContent: PageSliderViewModel.PageContent,
) = Box(modifier = Modifier.fillMaxSize()) {
    val display by pageContent.preview.display.collectAsStateWithLifecycle()
    LaunchedEffect(pageContent) { pageContent.observePreview() }

    display.frame?.let { frame ->
        val bitmap = remember(frame.bitmap) { frame.bitmap.asImageBitmap() }
        val imageSize = Size(bitmap.width.toFloat(), bitmap.height.toFloat())
        val params = remember { defaultZoomImageParams(PaddingValues(10.dp)) }
        val zoomMode = if (frame.finished) rememberEnableScale(params, rememberCoroutineScope()) else ScaleToFit
        val currentMode by rememberUpdatedState(zoomMode)
        val currentFrame by rememberUpdatedState(frame)
        val restored = remember(pageContent) {
            pageContent.viewport?.takeIf { it.source == frame.source && it.imageSize == imageSize }
        }
        val restoredOffset = remember { mutableStateOf(false) }
        val initialSize = remember { mutableStateOf(true) }
        val zoom = rememberZoomState(
            initialScale = restored?.scale ?: params.tapScale,
            initialScrollSize = restored?.imageSize ?: Size.Zero,
            initialExtentSize = restored?.extent ?: Size.Zero,
            onSizesChange = {
                currentMode.onSizesChange(this, params)
                if (initialSize.value && restored != null && extentSize == restored.extent && scrollSize == restored.imageSize) {
                    updateScale(restored.scale)
                    updateOffset(restored.offset)
                }
                initialSize.value = false
            },
            onScaleChange = { requested -> currentMode.onCoerceScale(this, params, requested) },
        )
        zoom.scrollSize = imageSize

        val previewModifier = if (BuildConfig.DEBUG) modifier.drawWithContent {
            drawContent()
            if (zoom.isReady && frame.finished) {
                PreviewDrawProbe.onDraw?.invoke(
                    PreviewViewport(frame.source, zoom.scrollSize, zoom.extentSize, zoom.scale, zoom.offset),
                )
            }
        } else modifier
        ZoomBox(
            modifier = previewModifier,
            zoomState = zoom,
            enableZoom = zoomMode.isZoomEnabled(zoom, params),
            scrollPadding = params.scrollPadding,
            pagerOrientation = pagerOrientation,
        ) {
            ShowImage(bitmap, zoomMode, zoom, params)
        }

        // Use the last measured viewport for the initial draw. The size callback
        // above will fit the picture if the returning layout has changed.
        SideEffect {
            if (!restoredOffset.value && restored != null && zoom.isReady) {
                zoom.updateOffset(restored.offset)
                restoredOffset.value = true
            }
        }
        LaunchedEffect(pageContent, zoom) {
            snapshotFlow {
                if (zoom.isReady && currentFrame.finished) {
                    PreviewViewport(currentFrame.source, zoom.scrollSize, zoom.extentSize, zoom.scale, zoom.offset)
                } else null
            }.filterNotNull().collect { viewport -> pageContent.viewport = viewport }
        }
    }

    if (display.unavailable) {
        Text(
            text = stringResource(R.string.page_unavailable_message),
            modifier = Modifier.align(Alignment.Center).padding(32.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    } else if (display.renderFailed || display.saveFailed || display.showApplyingCrop) {
        val message = when {
            display.renderFailed -> R.string.page_preview_render_failed
            display.saveFailed -> R.string.page_crop_save_failed
            else -> R.string.page_applying_crop
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            shape = MaterialTheme.shapes.small,
            tonalElevation = 3.dp,
        ) {
            Text(
                text = stringResource(message),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    } else if (display.frame?.finished != true) {
        WaitingOverlay(
            text = stringResource(R.string.loading),
            delayMillis = if (display.loadingFinished) 1000L else 0L,
        )
    }
}
