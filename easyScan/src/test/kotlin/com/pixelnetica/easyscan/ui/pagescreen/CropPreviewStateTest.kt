package com.pixelnetica.easyscan.ui.pagescreen

import com.pixelnetica.easyscan.data.DataFile
import com.pixelnetica.easyscan.data.Page.Status
import com.pixelnetica.easyscan.data.ViewerPage
import com.pixelnetica.easyscan.data.renderOwnedPreview
import com.pixelnetica.scanning.ScanOrientation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class CropPreviewStateTest {
    private val original = DataFile(DataFile.Id(1), "original.png")
    private val finished = DataFile(DataFile.Id(2), "finished.png")
    private val newFinished = DataFile(DataFile.Id(3), "new.png")
    private val finalFinished = DataFile(DataFile.Id(4), "final.png")
    private val normal = ScanOrientation.Normal

    private inner class Viewer(scope: CoroutineScope) {
        val rows = MutableStateFlow<ViewerPage?>(row(finished))
        val requests = mutableListOf<CropPreviewState.Source>()
        val availableChecks = mutableListOf<ViewerPage>()
        var available = true
        var completion: CompletableDeferred<String>? = null
        val preview = CropPreviewState(
            scope,
            rows,
            { page -> availableChecks.add(page); available },
            { file, orientation ->
                requests.add(CropPreviewState.Source(file, orientation))
                completion?.await() ?: file.path
            },
        )
        val display get() = preview.display.value
        fun attach(scope: CoroutineScope) = scope.launch { preview.observe() }
    }

    private fun row(file: DataFile, status: Status = Status.Complete, revision: Int = 1) =
        ViewerPage(status, revision, normal, file)

    @Test
    fun rendersEachFinishedFileAndOrientationOnce() = runTest {
        val viewer = Viewer(backgroundScope)
        viewer.completion = CompletableDeferred()
        viewer.attach(backgroundScope)
        runCurrent()
        viewer.rows.value = row(finished, Status.Output)
        runCurrent()
        assertEquals(1, viewer.requests.size)
        viewer.completion?.complete("ready")
        runCurrent()
        viewer.completion = null
        viewer.rows.value = row(finished, Status.Output).copy(orientation = normal.rotateCW())
        runCurrent()
        viewer.rows.value = row(newFinished, revision = 2)
        runCurrent()
        assertEquals(3, viewer.requests.size)
    }

    @Test
    fun returningViewerRetainsTheRenderedFrameThroughIntermediateStages() = runTest {
        val viewer = Viewer(backgroundScope)
        val attachment = viewer.attach(backgroundScope)
        runCurrent()
        val before = viewer.display.frame
        attachment.cancelAndJoin()
        val saved = viewer.preview.beginCrop()
        viewer.rows.value = row(original, Status.Input, 2)
        saved(Result.success(2))
        viewer.attach(backgroundScope)
        runCurrent()
        for (stage in listOf(Status.Original, Status.Pending)) {
            viewer.rows.value = row(original, stage, 2)
            runCurrent()
            assertEquals(before, viewer.display.frame)
        }
        viewer.rows.value = row(newFinished, revision = 2)
        runCurrent()
        assertEquals(newFinished, viewer.display.frame?.source?.file)
        assertEquals(listOf(finished, newFinished), viewer.requests.map { it.file })
    }

    @Test
    fun indicatorAndActionsFollowThePendingEditAndSettleWithTheBitmap() = runTest {
        val viewer = Viewer(backgroundScope)
        viewer.attach(backgroundScope)
        runCurrent()
        val saved = viewer.preview.beginCrop()
        assertFalse(viewer.display.actionable)
        advanceTimeBy(299)
        assertFalse(viewer.display.showApplyingCrop)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(viewer.display.showApplyingCrop)
        saved(Result.success(2))
        viewer.completion = CompletableDeferred()
        viewer.rows.value = row(newFinished, revision = 2)
        runCurrent()
        assertFalse(viewer.display.actionable)
        assertTrue(viewer.display.showApplyingCrop)
        viewer.completion?.complete("new")
        runCurrent()
        assertEquals("new", viewer.display.frame?.bitmap)
        assertTrue(viewer.display.actionable)
        assertFalse(viewer.display.showApplyingCrop)
        viewer.completion = null
        viewer.preview.beginCrop()(Result.success(3))
        viewer.rows.value = row(finalFinished, revision = 3)
        runCurrent()
        advanceTimeBy(300)
        runCurrent()
        assertFalse(viewer.display.showApplyingCrop)
    }

    @Test
    fun ignoresSupersededSavesAndDistinguishesWriteProcessingAndRenderFailures() = runTest {
        val viewer = Viewer(backgroundScope)
        val attachment = viewer.attach(backgroundScope)
        runCurrent()
        val first = viewer.preview.beginCrop()
        val latest = viewer.preview.beginCrop()
        first(Result.failure(IllegalStateException()))
        assertFalse(viewer.display.saveFailed)
        latest(Result.failure(IllegalStateException()))
        runCurrent()
        assertTrue(viewer.display.saveFailed)
        assertTrue(viewer.display.actionable)

        viewer.preview.beginCrop()(Result.success(2))
        viewer.rows.value = ViewerPage(Status.Invalid, 2, normal, null)
        runCurrent()
        assertTrue(viewer.display.unavailable)
        assertNull(viewer.display.frame)

        viewer.rows.value = row(finished, revision = 3)
        runCurrent()
        viewer.preview.beginCrop()(Result.success(4))
        val finishedAfterEdit = row(newFinished, revision = 4)
        viewer.completion = CompletableDeferred()
        viewer.rows.value = finishedAfterEdit
        runCurrent()
        advanceTimeBy(300)
        runCurrent()
        assertTrue(viewer.display.showApplyingCrop)
        viewer.completion?.completeExceptionally(IllegalStateException())
        runCurrent()
        assertTrue(viewer.display.renderFailed)
        assertFalse(viewer.display.unavailable)
        assertFalse(viewer.display.showApplyingCrop)
        assertFalse(viewer.display.actionable)
        assertEquals(finished, viewer.display.frame?.source?.file)
        assertEquals(finishedAfterEdit, viewer.rows.value)

        attachment.cancelAndJoin()
        viewer.preview.clearFrame()
        val nextPage = Viewer(backgroundScope)
        nextPage.attach(backgroundScope)
        runCurrent()
        first(Result.success(4))
        assertEquals(finished, nextPage.display.frame?.source?.file)
        assertTrue(nextPage.display.actionable)
    }

    @Test
    fun rechecksTheSameFinishedFileAndClearsTheFrameIfItIsGone() = runTest {
        val viewer = Viewer(backgroundScope)
        val attachment = viewer.attach(backgroundScope)
        runCurrent()
        viewer.rows.value = row(finished, Status.Output)
        runCurrent()
        assertEquals(1, viewer.requests.size)
        assertEquals(2, viewer.availableChecks.size)
        attachment.cancelAndJoin()
        viewer.available = false
        viewer.attach(backgroundScope)
        runCurrent()
        assertTrue(viewer.display.unavailable)
        assertNull(viewer.display.frame)
        assertEquals(1, viewer.requests.size)
    }

    @Test
    fun releasesOwnedInputExactlyOnceAfterConversionOrCancellation() = runTest {
        val acquired = AtomicInteger()
        val closed = AtomicInteger()
        val acquire = {
            acquired.incrementAndGet()
            AutoCloseable { closed.incrementAndGet() }
        }
        assertEquals("bitmap", renderOwnedPreview(acquire) { "bitmap" })
        val failed = runCatching { renderOwnedPreview(acquire) { error("conversion failed") } }
        assertTrue(failed.isFailure)
        val cancelledBefore = launch { renderOwnedPreview(acquire) { error("unexpected conversion") } }
        cancelledBefore.cancelAndJoin()
        assertEquals(2, acquired.get())
        assertEquals(2, closed.get())

        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val inFlight = launch {
            renderOwnedPreview(acquire) {
                entered.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
            }
        }
        try {
            entered.await()
            inFlight.cancel()
            assertEquals(3, acquired.get())
            assertEquals(2, closed.get())
        } finally {
            release.countDown()
        }
        inFlight.join()
        assertEquals(3, closed.get())
    }
}
