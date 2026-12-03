package com.pixelnetica.easyscan.ui.pagescreen

import com.pixelnetica.easyscan.data.DataFile
import com.pixelnetica.easyscan.data.Page
import com.pixelnetica.easyscan.data.ViewerPage
import com.pixelnetica.scanning.ScanOrientation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal class CropPreviewState<Bitmap>(
    private val scope: CoroutineScope,
    private val pages: Flow<ViewerPage?>,
    private val isAvailable: suspend (ViewerPage) -> Boolean,
    private val render: suspend (DataFile, ScanOrientation) -> Bitmap,
) {
    data class Source(val file: DataFile, val orientation: ScanOrientation)
    data class Frame<Bitmap>(val source: Source, val bitmap: Bitmap, val finished: Boolean)

    data class Display<Bitmap>(
        val frame: Frame<Bitmap>? = null,
        val actionable: Boolean = false,
        val showApplyingCrop: Boolean = false,
        val unavailable: Boolean = false,
        val saveFailed: Boolean = false,
        val renderFailed: Boolean = false,
        val loadingFinished: Boolean = false,
    )

    private data class Edit(val token: Long, val previous: Source?, val revision: Int? = null)
    private data class Crop(val pending: Edit? = null, val sequence: Long = 0L)
    private val crop = MutableStateFlow(Crop())
    private val mutableDisplay = MutableStateFlow(Display<Bitmap>())
    val display = mutableDisplay.asStateFlow()
    private var indicator: Job? = null
    private val pending get() = crop.value.pending

    fun beginCrop(): (Result<Int>) -> Unit {
        val edit = Edit(crop.value.sequence + 1, display.value.frame?.takeIf { it.finished }?.source)
        crop.value = Crop(edit, edit.token)
        mutableDisplay.value = display.value.copy(
            actionable = false, showApplyingCrop = false, saveFailed = false, renderFailed = false,
        )
        indicator?.cancel()
        indicator = scope.launch {
            delay(300)
            if (pending?.token == edit.token && display.value.frame?.finished == true) {
                mutableDisplay.value = display.value.copy(showApplyingCrop = true)
            }
        }
        return { result ->
            if (pending?.token == edit.token) {
                result.fold(
                    onSuccess = { crop.value = Crop(edit.copy(revision = it), edit.token) },
                    onFailure = {
                        // Publishing the failure before releasing the pending edit lets the
                        // observer restore actions only after revalidating the current file.
                        mutableDisplay.value = display.value.copy(
                            saveFailed = true, actionable = false, showApplyingCrop = false,
                        )
                        settleCrop()
                    },
                )
            }
        }
    }

    private fun settleCrop() {
        crop.value = crop.value.copy(pending = null)
        indicator?.cancel()
    }

    fun clearFrame() {
        mutableDisplay.value = display.value.copy(frame = null, actionable = false, showApplyingCrop = false)
    }

    suspend fun observe() = coroutineScope {
        mutableDisplay.value = display.value.copy(actionable = false)
        var rendering: Job? = null
        var renderingSource: Source? = null
        var renderSequence = 0
        var failedSource: Source? = null
        var currentPage: ViewerPage? = null

        combine(pages, crop) { page, crop -> page to crop.pending }.collect { (page, edit) ->
            currentPage = page
            if (page == null || page.status == Page.Status.Invalid ||
                (page.file != null && !isAvailable(page))
            ) {
                rendering?.cancel()
                renderingSource = null
                settleCrop()
                mutableDisplay.value = Display(unavailable = true)
                return@collect
            }

            val key = page.file?.let { Source(it, page.orientation) }
            val frame = display.value.frame
            val held = frame?.finished == true && edit != null
            if ((held && !matchesCrop(edit, page, key)) || key == null) {
                rendering?.cancel()
                renderingSource = null
                if (!held) {
                    mutableDisplay.value = display.value.copy(frame = null, actionable = false, unavailable = false)
                }
                return@collect
            }

            if (frame?.source == key) {
                rendering?.cancel()
                renderingSource = null
                if (matchesCrop(edit, page, key)) settleCrop()
                mutableDisplay.value = display.value.copy(
                    frame = if (frame.finished == page.isFinished) frame else frame.copy(finished = page.isFinished),
                    actionable = pending == null,
                    showApplyingCrop = pending != null && display.value.showApplyingCrop,
                    unavailable = false,
                    renderFailed = false,
                )
                return@collect
            }
            if (renderingSource == key || failedSource == key) return@collect

            rendering?.cancel()
            renderingSource = key
            val sequence = ++renderSequence
            failedSource = null
            mutableDisplay.value = display.value.copy(
                frame = frame.takeIf { held || page.isFinished && it?.finished == true },
                actionable = false,
                unavailable = false,
                renderFailed = false,
                loadingFinished = page.isFinished,
            )
            rendering = launch {
                try {
                    val bitmap = render(key.file, key.orientation)
                    ensureActive()
                    val latest = currentPage ?: return@launch
                    if (latest.file != key.file || latest.orientation != key.orientation) return@launch
                    val currentEdit = pending
                    val cropRendered = matchesCrop(currentEdit, latest, key)
                    if (!cropRendered && currentEdit != null && display.value.frame?.finished == true) return@launch
                    if (cropRendered) settleCrop()
                    mutableDisplay.value = Display(
                        frame = Frame(key, bitmap, latest.isFinished),
                        actionable = pending == null,
                        showApplyingCrop = pending != null && display.value.showApplyingCrop,
                        saveFailed = display.value.saveFailed,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    val latest = currentPage ?: return@launch
                    if (latest.file != key.file || latest.orientation != key.orientation) return@launch
                    val available = isAvailable(latest)
                    ensureActive()
                    if (pending?.token != edit?.token) return@launch
                    failedSource = key
                    settleCrop()
                    mutableDisplay.value = if (available) {
                        display.value.copy(actionable = false, showApplyingCrop = false, renderFailed = true)
                    } else {
                        Display(unavailable = true)
                    }
                } finally {
                    if (renderSequence == sequence) renderingSource = null
                }
            }
        }
    }

    private fun matchesCrop(edit: Edit?, page: ViewerPage, source: Source?): Boolean {
        val revision = edit?.revision ?: return false
        return source != null && page.isFinished && page.revision >= revision && source != edit.previous
    }
}
