package com.pixelnetica.easyscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.util.Size
import com.pixelnetica.design.lang.LanguageManager
import com.pixelnetica.easyscan.AppSettings
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.BuildConfig
import com.pixelnetica.easyscan.R
import com.pixelnetica.easyscan.EasyScanSettings
import com.pixelnetica.easyscan.PaperProperties
import com.pixelnetica.easyscan.UserProcessing
import com.pixelnetica.easyscan.appSettingsDataStore
import com.pixelnetica.easyscan.paperPropertiesDataStore
import com.pixelnetica.easyscan.userProcessingDataStore
import com.pixelnetica.scanning.ImageWriter
import com.pixelnetica.scanning.ImageWriterPdf
import com.pixelnetica.scanning.ImageWriterPng
import com.pixelnetica.scanning.ImageWriterTiff
import com.pixelnetica.scanning.RefineFeature
import com.pixelnetica.scanning.ScanCutout
import com.pixelnetica.scanning.ScanDetector
import com.pixelnetica.scanning.ScanOrientation
import com.pixelnetica.scanning.ScanPicture
import com.pixelnetica.scanning.ScanReader
import com.pixelnetica.scanning.ScanText
import com.pixelnetica.scanning.rectify
import com.pixelnetica.scanning.resize
import com.pixelnetica.scanning.withOrientation
import com.pixelnetica.support.Tag
import com.pixelnetica.support.cache
import com.pixelnetica.support.insert
import com.pixelnetica.support.distinctList
import com.pixelnetica.support.untwistList
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.*
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

data class ShareResult(
    val mimeType: String,
    val shareFiles: List<File>,
) {
    companion object {
        val Empty = ShareResult("", emptyList())
    }
}

interface EasyScanRepository {

    val pageIds: Flow<List<Page.Id>>

    fun queryPageViewports(representative: String, preview: Boolean): Flow<List<PageViewport>>

    fun queryPagePictureState(
        pageId: Page.Id,
        preview: Boolean,
        requiredStatus: Page.Status?,
        ): Flow<PageState>

    fun insertPages(
        uriList: List<Uri>,
        startPageId: Page.Id = Page.Id.Undefined,
        insertAfter: Boolean = true,
        callback: suspend EasyScanRepository.(List<Page.Id>) -> Unit = { }
    )

    fun checkPage(pageId: Page.Id, checked: Boolean, representative: String)

    fun checkAllPages(checked: Boolean, representative: String)

    fun deleteCheckedPages(representative: String)

    fun movePage(idFrom: Page.Id, idTo: Page.Id)

    fun reorderPages(pages: List<Page.Id>)

    fun deletePages(vararg pageId: Page.Id)

    fun rotatePage(pageId: Page.Id, clockwise: Boolean)

    fun queryPageProfile(pageId: Page.Id): Flow<PageProfile?>

    fun setPageShadows(pageId: Page.Id, shadows: Boolean)

    fun setPageProfile(pageId: Page.Id, profile: RefineFeature.Profile.Type)

    fun setPageOrientation (pageId: Page.Id, orientation: ScanOrientation)

    fun setPageCutout(
        pageId: Page.Id,
        cutout: ByteArray,
        orientation: ScanOrientation,
        rotated: Boolean,
        onSaved: (Result<Int>) -> Unit,
    )
    fun queryViewerPage(pageId: Page.Id): Flow<ViewerPage?>
    suspend fun isViewerFileAvailable(pageId: Page.Id, page: ViewerPage): Boolean
    suspend fun renderViewerBitmap(file: DataFile, orientation: ScanOrientation): Bitmap

    fun queryOriginalPicture(pageId: Page.Id): Flow<ScanPicture?>

    fun queryRecognitionLookup(pageId: Page.Id): Flow<RectF?>

    fun queryRecognitionProgress(pageId: Page.Id): Flow<Int>

    fun queryRecognitionFailures(pageId: Page.Id): Flow<Boolean>
    fun queryTextProfile(pageId: Page.Id): Flow<TextProfile?>
    suspend fun acknowledgeTextProfile(pageId: Page.Id, profile: TextProfile)
    suspend fun saveTextDraft(pageId: Page.Id, resultId: String?, modified: ScanText): Boolean


    fun queryOriginalText(pageId: Page.Id): Flow<ScanText>

    fun queryModifiedText(pageId: Page.Id): Flow<ScanText>

    fun queryRecognitionTask(pageId: Page.Id): Flow<Page.RecognitionTask>

    fun refreshRecognition(pageId: Page.Id, initialOnly: Boolean = false)
    fun cancelRecognition(pageId: Page.Id, generation: Long)

    fun deleteRecognition(pageId: Page.Id)

    fun updateModifiedText(pageId: Page.Id, text: ScanText)

    fun queryPagesHaveText(pages: List<Page.Id>): Flow<Boolean>

    /** Whether any of these pages has lost the image it would be exported from. */
    fun queryPagesUnavailable(pages: List<Page.Id>): Flow<Boolean>

    fun createShareSession(type: ShareSession.Type, pages: List<Page.Id>)

    fun queryHasShareSessions(): Flow<Boolean>

    fun queryShareResult(): Flow<ShareResult>

    /**
     * Why the last export produced nothing, as the exception that stopped it.
     * Writing a document goes through the file system and the SDK's writers,
     * either of which can refuse, and a user who asked for a document is owed
     * an answer when none arrives.
     */
    fun queryShareFailure(): Flow<String>

    fun queryPagePaperSize(pageId: Page.Id): Flow<Page.Paper.Predefined>

    fun queryPageOrientation(pageId: Page.Id): Flow<Page.Paper.Orientation>

    fun setPagePaper(pageId: Page.Id, paper: Page.Paper, paperOrientation: Page.Paper.Orientation)

    fun ensurePageText(pageId: Page.Id, hasText: Boolean)

    class PageBitmap(val pageId: Page.Id, val bitmap: Bitmap?)
    fun queryPagePreviews(pageIds: List<Page.Id>): Flow<List<PageBitmap>>
}

class DefaultEasyScanRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val easyScanDao: EasyScanDao,
    private val languageManager: LanguageManager,
) : EasyScanRepository, CoroutineScope {

    init {
        instances++

        check(instances == 1) {
            "Repository must me a singleton"
        }
    }

    private val errorHandler = CoroutineExceptionHandler { _, error ->
        log.e("Repository error ${error.message.orEmpty()}")
    }

    private val scope = RepositoryScope(errorHandler)

    override val coroutineContext: CoroutineContext = scope.coroutineContext

    private val pagesDir: File by lazy {
        File(context.filesDir, PAGES_DIR).apply {
            mkdirs()
        }
    }

    private val shareDir: File by lazy {
        File(context.cacheDir, SHARE_DIR).apply {
            mkdirs()
        }
    }

    private fun makeShareFile(name: String) = File(shareDir, name)

    /**
     * Removes the files of earlier exports, keeping [current].
     *
     * An exported file is handed to another application as a content URI, and
     * that application reads it when it gets round to it - after the chooser
     * is gone, sometimes after this one has been swapped out. So the newest
     * export stays and the ones before it go, which is what keeps the cache
     * directory from growing without ever pulling a file out from under the
     * share that is being acted on.
     */
    private fun sweepShareFiles(current: List<File>) {
        val keep = current.mapTo(mutableSetOf()) { it.name }
        shareDir.listFiles()?.forEach { file ->
            if (file.name !in keep) {
                file.delete()
            }
        }
    }

    private fun makeTmpImageFile(block: File.() -> Unit) =
        File.createTempFile("scpx-", ".png").apply {
            try {
                block()
            } catch (error: Throwable) {
                // A written file is renamed into the page store by withdraw().
                // One that was never written has nothing to be renamed, and
                // nothing else knows its name, so it goes now rather than
                // waiting for a process exit that on Android rarely comes.
                delete()
                throw error
            }
        }

    private fun DataFile.withdraw(file: File) = apply {
        val target = buildFile(pagesDir).apply {
            parentFile?.mkdirs()
        }

        check(file.renameTo(target)) {
            "Cannot move from $file to $target"
        }
    }

    /**
     * Page files are moved into place by [withdraw] *before* the database
     * transaction that records them commits, so for a moment a file exists on
     * disk that the store does not yet admit to owning. File housekeeping and
     * page writes take turns through this lock, so housekeeping never inspects
     * a page that is only half written.
     *
     * Always taken **outside** a database transaction, never inside one: a
     * page write holding a transaction while waiting for this lock, against
     * housekeeping holding the lock while it queries, is a deadlock.
     */
    private val pageFileLock = Mutex()

    internal suspend fun <T> withPageFiles(block: suspend () -> T): T =
        pageFileLock.withLock { block() }

    /**
     * Run a page transaction that also moves files into the page store.
     *
     * The lock is taken here, around the transaction rather than inside it,
     * which is the order that keeps [pageFileLock] free of deadlock. Stages
     * that only rewrite rows do not need this and call the dao directly.
     */
    private suspend fun withPageFileTransaction(
        pageIds: Set<Page.Id>,
        requiredStatus: Page.Status,
        block: suspend EasyScanDao.(Page) -> Unit,
    ) = withPageFiles {
        easyScanDao.withPages(pageIds, requiredStatus, block)
    }

    // Store existing picture
    private val pictureCache = WeakHashMap<DataFile, ScanPicture>()

    private fun DataFile.withdrawPictureFile(pictureFile: PictureFile) =
        withdraw(pictureFile.file).apply {
            pictureCache.insert(this) {
                pictureFile.picture
            }
        }.id

    /**
     * Load a page's picture, or report that its file is no longer there.
     *
     * A page's row and its image file are separate stores and they do drift
     * apart on real devices - a storage cleaner, a restore, or a page saved
     * while file housekeeping was running. That is a page-level failure, not
     * an I/O error worth propagating, so it comes back as no picture. A file
     * that is present but unreadable is a different problem and still raises.
     */
    private suspend fun loadPicture(dataFile: DataFile): ScanPicture? {
        val picture = try {
            pictureCache.cache(dataFile) {
                withContext(Dispatchers.IO) {
                    FileInputStream(dataFile.buildFile(pagesDir)).use { stream ->
                        ScanPicture.load(stream)
                    }
                }
            }
        } catch (missingFile: FileNotFoundException) {
            log.e("Page file ${dataFile.path} is gone: ${missingFile.message.orEmpty()}")
            return null
        }

        // Return a copy to process
        return ScanPicture(picture)
    }

    /** The message a page carries once its image file has gone missing. */
    private val missingFileMessage: String
        get() = context.getString(R.string.page_error_image_file_missing)

    /**
     * The one way into a page's stored picture.
     *
     * Every screen resolves a page through here, so the handling of a page
     * whose file has gone missing lives in one place rather than in each
     * caller.
     */
    private suspend fun pagePictureState(
        pageId: Page.Id,
        preview: Boolean,
        requiredStatus: Page.Status? = null,
    ): PageState? =
        easyScanDao.getPagePictureState(
            pageId,
            preview,
            requiredStatus,
            ::loadPicture,
            missingFileMessage,
        )

    private suspend fun ownedCompletePicture(state: ShareItemState): ScanPicture =
        withPageFiles {
            loadPicture(state.complete.completeImageFileId)
        } ?: abortExportForMissingFile(state.page.id)

    /**
     * The page's file turned out to be gone while exporting it. Record that
     * against the page and stop the export: a document quietly missing a page
     * is worse than none, and the record is what lets the next attempt explain
     * itself instead of failing the same silent way again.
     */
    private suspend fun abortExportForMissingFile(pageId: Page.Id): Nothing {
        failMissingFile(pageId)
        error("The image for page ${pageId.id} is no longer on the device")
    }

    /** Record that a page's image file is gone, so it stays failed after a restart. */
    private suspend fun failMissingFile(pageId: Page.Id) {
        easyScanDao.getPage(pageId, Page.Status.entries.toSet())?.let { page ->
            easyScanDao.failedPage(PageFailedStatus(page, missingFileMessage))
        }
    }

    private suspend fun getDataFile(fileId: DataFile.Id) =
        checkNotNull(easyScanDao.getDataFile(fileId)) {
            "Data file $fileId is missed."
        }

    private fun Long.formatHex() = toString(16).padStart(8, '0')
    private suspend fun createPageFile(
        page: Page,
        prefix: String,
        suffix: String = ".png",
    ): DataFile =
        easyScanDao.createDataFile { fileId ->
            DataFile(fileId, "page-${page.id.id.formatHex()}${File.separatorChar}$prefix$suffix")
        }

    /**
     * Typed pair for ScanPicture and File
     */
    private class PictureFile(val picture: ScanPicture, val file: File)

    // Save picture to given file
    private fun ScanPicture.writeTmpFile() = PictureFile(
        this,
        makeTmpImageFile {
            FileOutputStream(this).use {
                this@writeTmpFile.write(it, false)
            }
        })

    private fun ScanPicture.makePreview() = ScanPicture(this).also { preview ->
        preview.resize(previewSize, true)
    }

    // Skip "Cancellation" exception
    private inline fun <T> Result<T>.onError(action: (Throwable) -> Unit): Result<T> =
        if (exceptionOrNull() is CancellationException) {
            this
        } else {
            onFailure(action)
        }

    private class InputData(
        val image: PictureFile,
        val preview: PictureFile,
        val initialOrientation: ScanOrientation,
        val detectedCutout: ScanCutout,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun lookupInitialPages() = easyScanDao
        .queryInitialPages()
        .filter { it.isNotEmpty() }
        .distinctUntilChanged()
        .mapLatest { pages ->
            pages.associate { page: Page ->
                page.id to runCatching {
                    // Load picture from specified URI. Do not close this
                    // picture or its preview: writeTmpFile hands both wrappers
                    // to the page cache together with the saved files, so they
                    // stay owned by the cache after this block.
                    val picture = ScanPicture(context, checkNotNull(page.initialUri))

                    // Reset orientation for data file
                    val initialOrientation = picture.orientation
                    picture.orientation = ScanOrientation.Undefined

                    // Save images outside transaction
                    val image = picture.writeTmpFile()
                    val preview = picture.makePreview().writeTmpFile()

                    val cutout = picture.detectCutout()

                    InputData(image, preview, initialOrientation, cutout)
                }
            }
        }.onEach { data ->
            withPageFileTransaction(data.keys, Page.Status.Initial) { page ->
                runCatching {
                    with(data.getValue(page.id).getOrThrow()) {
                        insertInput(
                            Input(
                                page.id,
                                createPageFile(page, "input").withdrawPictureFile(image),
                                createPageFile(page, "input-preview").withdrawPictureFile(preview),
                                initialOrientation,
                                detectedCutout,
                            )
                        )

                        updatePageInput(
                            PageInputStatus(
                                page = page,
                                orientation = initialOrientation
                            )
                        )
                    }
                }.onError {
                    easyScanDao.failedPage(PageFailedStatus(page, it.message.orEmpty()))
                }
            }
        }

    private class OriginalData(
        val image: PictureFile,
        val preview: PictureFile,
        val cutout: ScanCutout,
        val undefinedCutout: Boolean,
        val detectedOrientation: ScanOrientation,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun lookupPageInputs() = easyScanDao
        .queryPageInputs()
        .filter { list ->
            list.isNotEmpty()
        }
        .distinctUntilChanged()
        .map { list ->
            list.map { pageInput ->
                val state = pagePictureState(pageInput.page.id, false)

                pageInput.copy(picture = state?.picture)
            }.filter {
                it.picture != null
            }
        }
        .mapLatest { items ->
            // Prepare ScanDetector for each set of images. The detector holds
            // native memory, so use{} releases it as soon as this batch is
            // processed - including when a newer emission cancels this one.
            val languageManager = LanguageManager.getInstance(context = context)
            languageManager.detectorPath.first()?.let {
                ScanDetector(it)
            }.use { orientationDetector ->
                items.associate { (page, input, inputPicture) ->
                    page.id to runCatching {
                        // Setup cutout
                        val (cutout, undefined) = when (page.resetCutout) {
                            Page.ResetCutout.Reset -> Pair(
                                input.inputCutout,
                                !input.inputCutout.isDefined
                            )

                            Page.ResetCutout.Setup -> Pair(checkNotNull(page.cutout) {
                                "User cutout is not defined!"
                            }, false)

                            Page.ResetCutout.Expand -> Pair(ScanCutout(input.inputCutout).apply {
                                expand()
                            }, false)
                        }

                        val picture = checkNotNull(inputPicture) {
                            "Cannot load the input picture!"
                        }

                        picture.rectify(cutout)

                        // Try to detect orientation of text AFTER rectify to cutout was found
                        val detectedOrientation =
                            if (page.autoDetectOrientation && orientationDetector != null && picture.detectOrientation(orientationDetector)) {
                                picture.orientation
                        } else {
                            ScanOrientation.Undefined
                        }

                        OriginalData(
                            picture.writeTmpFile(),
                            picture.makePreview().writeTmpFile(),
                            cutout,
                            undefined,
                            detectedOrientation,
                        )
                    }
                }
            }
        }
        .onEach { data ->
            // Simple setup cutout
            // There isn't any processing
            withPageFileTransaction(data.keys, Page.Status.Input) { page ->
                runCatching {
                    with(data.getValue(page.id).getOrThrow()) {
                        insertOriginal(
                            Original(
                                page.id,
                                createPageFile(page, "original").withdrawPictureFile(image),
                                createPageFile(
                                    page,
                                    "original-preview"
                                ).withdrawPictureFile(preview),
                            )
                        )

                        invalidateRecognition(page.id)
                        updatePageOriginal(
                            PageOriginalStatus(
                                page = page,
                                cutout = cutout,
                                undefinedCutout = undefinedCutout,
                            )
                        )

                        if (detectedOrientation.isDefined()) {
                            updatePageDetectedOrientation(DetectedOrientation(page.id, detectedOrientation))
                        }
                    }
                }.onError {
                    easyScanDao.failedPage(PageFailedStatus(page, it.message.orEmpty()))
                }
            }
        }

    private fun lookupPageOriginals() = easyScanDao
        .queryPageOriginals()
        .filter { it.isNotEmpty() }
        .distinctUntilChanged()
        .onEach { items ->
            items.associateBy { item -> item.page.id }.apply {
                easyScanDao.withPages(keys, Page.Status.Original) { page ->
                    runCatching {
                        with (getValue(page.id)) {
                            // Simple create Pending without any processing
                            insertPending(
                                Pending(
                                    page.id,
                                    original.originalImageFileId,
                                    original.originalPreviewFileId,
                                    )
                            )
                            updatePageStatus(PageStatus(page, Page.Status.Pending))
                        }
                    }.onFailure {
                        easyScanDao.failedPage(PageFailedStatus(page, it.message.orEmpty()))
                    }
                }
            }
        }
    private class CompleteData(
        val image: File,
        val preview: File,
        val source: Page,
        val originalFile: DataFile.Id,
    ) {
        fun discard() {
            image.delete()
            preview.delete()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun lookupPendingPages() = easyScanDao.queryPendingPages()
        .mapLatest { items ->
            val staged = mutableMapOf<Page.Id, Result<CompleteData>>()
            try {
                for (item in items) {
                    val page = item.page
                    val source = item.original.originalImageFileId
                    staged[page.id] = try {
                        val picture = withPageFiles {
                            checkNotNull(loadPicture(source))
                        }
                        val result = picture.use {
                            it.refine(listOf(RefineFeature.Shadows(page.strongShadows), RefineFeature.Profile(page.profileType)))
                            val image = it.writeTmpFile().file
                            try {
                                val preview = it.makePreview().use { preview -> preview.writeTmpFile().file }
                                CompleteData(image, preview, page, source)
                            } catch (failure: Throwable) {
                                image.delete()
                                throw failure
                            }
                        }
                        Result.success(result)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Result.failure(failure)
                    }
                }
                withPageFileTransaction(staged.keys, Page.Status.Pending) { page ->
                    val input = items.first { it.page.id == page.id }
                    if (page.profileType != input.page.profileType || page.strongShadows != input.page.strongShadows ||
                        page.statusCount != input.page.statusCount || page.orientation != input.page.orientation ||
                        queryOriginalImage(page.id).first()?.fileId != input.original.originalImageFileId) {
                        return@withPageFileTransaction
                    }
                    try {
                        val result = staged.getValue(page.id).getOrThrow()
                        val image = createPageFile(page, "complete").withdraw(result.image).id
                        val preview = createPageFile(page, "complete-preview").withdraw(result.preview).id
                        insertComplete(Complete(page.id, image, preview,
                            completedProfile = result.source.profileType,
                            completedShadows = result.source.strongShadows,
                            completedOriginalFile = result.originalFile.id,
                            completedOrientation = result.source.orientation))
                        insertPending(Pending(page.id, image, preview))
                        updatePageStatus(PageStatus(page, Page.Status.Complete))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        failedPage(PageFailedStatus(page, failure.message.orEmpty()))
                    }
                }
            } finally {
                staged.values.forEach { it.getOrNull()?.discard() }
            }
        }

    private class OutputData(
        val image: PictureFile,
        val orientation: ScanOrientation,
        val estimatedSize: Long
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun lookupPageCompletes() = easyScanDao
        .queryPageCompletes()
        .filter { it.isNotEmpty() }
        .distinctUntilChanged()
        .map { list ->
            list.map { pageComplete: PageComplete ->
                val state = pagePictureState(pageComplete.page.id, false)

                pageComplete.copy(picture = state?.picture)
            }.filter {
                it.picture != null
            }
        }
        .mapLatest { items ->
            items.associate { (page, _, completePicture) ->
                page.id to runCatching {
                    val picture = checkNotNull(completePicture) {
                        "Cannot load the pending picture."
                    }

                    val outputFile = PictureFile(picture, makeTmpImageFile {
                        ImageWriterPng(this).use { writer ->
                            writer.setupPaperSize(page)

                            picture.orientation = page.orientation
                            writer.write(picture)
                        }
                    })

                    OutputData(outputFile, page.orientation, outputFile.file.length())
                }
            }
        }.onEach { data ->
            withPageFileTransaction(data.keys, Page.Status.Complete) { page ->
                runCatching {
                    with(data.getValue(page.id).getOrThrow()) {
                        insertOutput(
                            Output(
                                page.id,
                                createPageFile(page, "output").withdrawPictureFile(image),
                                orientation,
                                estimatedSize
                            )
                        )

                        updatePageStatus(PageStatus(page, Page.Status.Output))
                    }
                }.onError {
                    easyScanDao.failedPage(PageFailedStatus(page, it.message.orEmpty()))
                }
            }
        }

    private data class RecognitionInput(
        val generation: Long,
        val image: DataFile.Id,
        val orientation: ScanOrientation,
    )

    private val recognitionFailures = MutableSharedFlow<Pair<Page.Id, Boolean>>(extraBufferCapacity = 16)

    override fun queryRecognitionFailures(pageId: Page.Id): Flow<Boolean> =
        recognitionFailures.filter { it.first == pageId }.map { it.second }

    override fun queryTextProfile(pageId: Page.Id) = easyScanDao.queryTextProfile(pageId).distinctUntilChanged()

    override suspend fun acknowledgeTextProfile(pageId: Page.Id, profile: TextProfile) {
        val id = profile.resultId ?: return
        val image = profile.completedImage ?: return
        if (profile.mismatch) easyScanDao.acknowledgeTextProfile(pageId, id, image, profile.acknowledgmentFlag)
    }

    override suspend fun saveTextDraft(pageId: Page.Id, resultId: String?, modified: ScanText) =
        easyScanDao.saveTextDraft(pageId, resultId, modified)

    private fun lookupRecognitionTasks(): Flow<Unit> = flow {
        supervisorScope {
            val requests = mutableMapOf<Page.Id, Pair<RecognitionInput, Job>>()
            easyScanDao.queryRecognitionTasks().collect { pages ->
                val ids = pages.mapTo(mutableSetOf()) { it.page.id }
                requests.keys.filter { it !in ids }.forEach { requests.remove(it)?.second?.cancel() }
                pages.forEach { request ->
                    val page = request.page
                    val task = page.recognitionTask
                    val input = RecognitionInput(task.generation, request.complete.completeImageFileId, page.orientation)
                    val previous = requests[page.id]
                    if (previous?.first == input) {
                        task.modifiedText?.close()
                    } else {
                        previous?.second?.cancel()
                        val reader = launch(start = CoroutineStart.LAZY) {
                            try {
                                runRecognition(request)
                            } finally {
                                task.modifiedText?.close()
                            }
                        }
                        requests[page.id] = input to reader
                        reader.start()
                    }
                }
                emit(Unit)
            }
        }
    }

    private suspend fun CoroutineScope.runRecognition(request: PageComplete) {
        val page = request.page
        val task = page.recognitionTask
        if (task.job != Page.RecognitionTask.Job.Recognize) {
            easyScanDao.finishRecognition(request, null)
            return
        }
        try {
            val store = languageManager.languageStore.first()
            val languages = task.languages ?: store.languages
            if (languages.isBlank()) {
                easyScanDao.finishRecognition(request, null)
                return
            }
            val picture = withPageFiles {
                checkNotNull(loadPicture(request.complete.completeImageFileId))
            }
            val pageId = page.id
            picture.use {
                it.orientation = page.orientation
                easyScanDao.commitRecognitionProgress(request, Recognition(pageId, 0, null))
                ScanReader(store.directory, languages, object : ScanReader.ProgressCallback {
                    override fun onCancel(page: Int, words: Int) = !isActive

                    override fun onProgress(page: Int, progress: Int, box: RectF?) {
                        runBlocking(coroutineContext) {
                            easyScanDao.commitRecognitionProgress(request, Recognition(pageId, progress, box))
                        }
                    }
                }).use { reader -> it.read(reader) }
                yield()
                it.scanText.use { result ->
                    val committed = easyScanDao.finishRecognition(request, result)
                    if (committed && !result.isTextReady && task.hasSavedText) {
                        recognitionFailures.tryEmit(page.id to true)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            log.e("Cannot recognize page ${page.id.id}: ${failure.message.orEmpty()}")
            if (easyScanDao.finishRecognition(request, null)) recognitionFailures.tryEmit(page.id to false)
        }
    }

    /**
     * Extracts fonts for visible footer text and, when enabled in a debug
     * build, the recognized-text overlay. Invisible OCR uses the built-in font.
     *
     * The files belong to the export that asked for them: it deletes them once
     * the writer reading them is closed.
     */
    private fun extractPdfFonts(showText: Boolean): List<File> {
        val fonts = mutableListOf<File>()
        try {
            val assets = if (BuildConfig.DEBUG && showText) setOf(
                "fonts/NotoSans-Regular.ttf",
                "fonts/NotoSansArabic-Regular.ttf",
                "fonts/NotoSansJP-Regular.ttf",
                "fonts/NotoSansKR-Regular.ttf",
                "fonts/NotoSansHebrew-Regular.ttf",
                "fonts/NotoSansDevanagari-Regular.ttf",
                "fonts/NotoSansSC-Regular.ttf",
                "fonts/NotoSansTC-Regular.ttf",
                "fonts/NotoSansMyanmar-Regular.ttf",
            ) else setOf("fonts/NotoSans-Regular.ttf")
            assets.forEach { assetPath ->
                val name =
                    if (BuildConfig.DEBUG) {
                        // Extract file name
                        val pattern = Regex("(?<=/)(.*?)(?=\\.)")
                        pattern.findAll(assetPath).lastOrNull()?.let { result ->
                            result.groupValues[1]
                        }?.let {
                            "$it-"
                        }.orEmpty()
                    }
                    else ""

                // Recorded before it is filled, so a copy that fails leaves
                // its half-written file to the cleanup below rather than to
                // nobody.
                val font = File.createTempFile("px-${name}", ".ttf")
                fonts += font

                context.assets.open(assetPath).use { input ->
                    font.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        } catch (error: Throwable) {
            // Nothing is handed back, so no caller can delete what was
            // extracted before the failure.
            fonts.forEach { it.delete() }
            throw error
        }

        return fonts
    }

    private fun lookupShareSessions() = easyScanDao
        .queryShareSessionItems()
        .distinctList()
        .untwistList()
        .map { sessionItems ->
            val title = "easyScan-${
                System.currentTimeMillis()
                    .toString(16)
                    .padStart(12, '0')
                    .uppercase()
            }"

            runCatching {
                if (sessionItems.items.size != easyScanDao.getShareItemCount(sessionItems.session.id)) {
                    // A page asked for is not among the ones that can be
                    // written - its image went missing, most likely between
                    // this export being asked for and it running. Exporting
                    // the rest would hand back a document quietly missing a
                    // page, so nothing is produced. The session still ends,
                    // which is what stops the dialog waiting.
                    return@runCatching ShareResult.Empty
                }

                when (sessionItems.session.type) {
                    ShareSession.Type.PNG -> {
                        val total = sessionItems.items.size
                        // Compute page count digits
                        val pageSuffixDigits = numDigits(total)
                        val outputs = sessionItems.items.map { state ->
                            // Append index for multiple files
                            val pageSuffix = if (total > 1)
                                "-${
                                    (state.item.shareOrder + 1).toString()
                                        .padStart(pageSuffixDigits, '0')
                                }"
                            else
                                ""

                            // Simple copy output file!
                            // No re-compression
                            val shareFile = makeShareFile("$title$pageSuffix.png")
                            val outputFile = getDataFile(state.output.outputFileId).buildFile(pagesDir)

                            try {
                                outputFile.copyTo(shareFile, true)
                            } catch (missingFile: FileNotFoundException) {
                                // Asking first and copying second would leave a
                                // gap for the file to vanish in between, so the
                                // copy itself is what reports it.
                                abortExportForMissingFile(state.page.id)
                            }

                            shareFile
                        }

                        ShareResult("image/png", outputs)
                    }

                    ShareSession.Type.TIFF -> {
                        makeShareFile("$title.tif").let { shareFile ->
                            ImageWriterTiff(shareFile).use { writer ->
                                sessionItems.items.forEach { state ->
                                    // Load picture from Complete; use{} releases its
                                    // native pixels as soon as the page is written
                                    ownedCompletePicture(state).use { picture ->
                                        picture.orientation = state.page.orientation

                                        writer.setupPaperSize(state.page)
                                        writer.write(picture)
                                    }
                                }
                            }

                            ShareResult("image/tiff", listOf(shareFile))
                        }
                    }

                    ShareSession.Type.PDF -> {
                        // Get application settings
                        val settings = context
                            .appSettingsDataStore
                            .data.catch { emit(EasyScanSettings.AppSettingsSerializer.defaultValue) }
                            .first()

                        makeShareFile("$title.pdf").let { shareFile ->
                            // Setup global PDF options:
                            // The fonts come out of the assets as files the
                            // writer reads while it writes, so they live
                            // exactly as long as the writer does.
                            val fonts = extractPdfFonts(settings.showPdfHiddenText)

                            try {
                                ImageWriterPdf(shareFile).use { writer ->
                                    writer.setFontFiles(fonts)

                                    // Compression level for colored images
                                    val imageCompression: ImageWriterPdf.ImageCompression = when (settings.imageCompression) {
                                        AppSettings.ImageCompression.LOSSLESS -> ImageWriterPdf.ImageCompression.Lossless
                                        AppSettings.ImageCompression.LOW -> ImageWriterPdf.ImageCompression.Low
                                        AppSettings.ImageCompression.MEDIUM -> ImageWriterPdf.ImageCompression.Medium
                                        AppSettings.ImageCompression.HIGH -> ImageWriterPdf.ImageCompression.High
                                        AppSettings.ImageCompression.EXTREME -> ImageWriterPdf.ImageCompression.Extreme
                                        else -> throw IllegalArgumentException("Unknown image compression ${settings.imageCompression}")
                                    }
                                    // The writer copies the compression setting, so the
                                    // native compression object can be released right away
                                    imageCompression.use { writer.setImageCompression(it) }

                                    // Debug options to show hidden text only for DEBUG
                                    writer.showHiddenText(settings.showPdfHiddenText and BuildConfig.DEBUG)

                                    // Per-page processing
                                    sessionItems.items.forEach { state ->

                                        // Setup per-page PDF options
                                        writer.setupPaperSize(state.page)

                                        val modifiedText =
                                            if (state.page.recognitionTask.hasSavedText) {
                                                state.text?.modified
                                            } else {
                                                null
                                            }

                                        // Load a picture from Complete; use{} releases its
                                        // native pixels as soon as the page is written
                                        ownedCompletePicture(state).use { picture ->
                                            // Setup the picture. The picture copies the
                                            // assigned text, so a freshly created empty
                                            // fallback is released right away; a recognized
                                            // text stays owned by its page state.
                                            picture.orientation = state.page.orientation
                                            if (modifiedText != null) {
                                                picture.scanText = modifiedText
                                            } else {
                                                ScanText().use { picture.scanText = it }
                                            }

                                            // Write the picture
                                            writer.write(picture)
                                        }
                                    }
                                }
                            } finally {
                                fonts.forEach { it.delete() }
                            }

                            ShareResult("application/pdf", listOf(shareFile))
                        }
                    }

                    ShareSession.Type.Text -> {
                        makeShareFile("$title.txt").let { shareFile ->
                            shareFile.bufferedWriter().use { writer ->
                                sessionItems.items.forEach {state ->
                                    if (state.page.recognitionTask.hasSavedText) {
                                        val text = state.text?.modified?.text.orEmpty()
                                        if (text.isNotEmpty()) {
                                            writer.write(text)

                                            // TODO: May be write page number???
                                            writer.newLine()
                                        }
                                    }
                                }
                            }
                            ShareResult("text/plain", listOf(shareFile))
                        }
                    }
                }

            }.onSuccess { share ->
                if (share != ShareResult.Empty) {
                    shareResult.emit(share)

                    // An export that produced nothing leaves the files of the
                    // one before it alone: they may be being read right now.
                    sweepShareFiles(share.shareFiles)
                }
            }.onFailure { error ->
                // The export wrote nothing, so there is nothing to hand to the
                // chooser and nothing to sweep: the files of the previous
                // export are still the newest ones there are. The exception is
                // reported as its class and message, which is what the dialog
                // shows.
                shareFailure.emit(error.toString())
            }
            easyScanDao.deleteShareSession(sessionItems.session.id)
        }

    private fun lookupOrphanShareSessions() = easyScanDao
        .queryOrphanShareSessions()
        .distinctUntilChanged()
        .filter { it / 10 > 0 }
        .onEach {
            easyScanDao.deleteOrphanShareSessions()
        }

    private val shareResult = MutableSharedFlow<ShareResult>()
    override fun queryShareResult(): Flow<ShareResult> =
        shareResult.asSharedFlow()

    private val shareFailure = MutableSharedFlow<String>()
    override fun queryShareFailure(): Flow<String> =
        shareFailure.asSharedFlow()


    private fun lookupUselessFiles() = easyScanDao
        .queryDataFiles()
        .map { dataFiles ->
            // Transform to path
            dataFiles.map { dataFile->
                dataFile.buildFile(pagesDir)
            }.toSet()
        }
        .onEach { usedFiles ->
            sweepUselessFiles(usedFiles)
        }

    /**
     * Delete every page file the store no longer references, then drop the
     * data-file rows that went with them.
     *
     * [usedFiles] is the set of referenced files carried by the database
     * emission that triggered this sweep.
     */
    internal suspend fun sweepUselessFiles(usedFiles: Set<File>) = withPageFiles {
        // [usedFiles] is a first filter, not the verdict. It was read when the
        // emission was produced, so a page saved since then is missing from it
        // through no fault of its own - and deleting a file a page still
        // points at is what leaves that page permanently unopenable. Anything
        // this set condemns is therefore confirmed against the store as it
        // stands now, read once and only if there is something to confirm.
        var referenced: Set<File>? = null

        pagesDir.walk().forEach { file ->
            when {
                file.isFile ->
                    if (!usedFiles.contains(file)) {
                        val current = referenced ?: easyScanDao.getDataFilePaths()
                            .mapTo(mutableSetOf()) { path -> File(pagesDir, path) }
                            .also { referenced = it }

                        if (!current.contains(file)) {
                            file.delete()
                        }
                    }

                file.isDirectory ->
                    if (file.listFiles().isNullOrEmpty()) {
                        file.delete()
                    }
            }
        }

        // Cleanup table
        easyScanDao.clearUselessFiles()
    }
    init {
        launch {
            coroutineScope {
                languageManager.requestServer("https://www.pixelnetica.com/products/OCR/dst/", 1)
                languageManager.ensureArchives(1)    // Delete old archives with other codes
            }

            // Start DB-routines after initialization of languages
            lookupInitialPages().launchIn(this)
            lookupPageInputs().launchIn(this)
            lookupPageOriginals().launchIn(this)
            lookupPendingPages().launchIn(this)
            lookupPageCompletes().launchIn(this)
            lookupRecognitionTasks().launchIn(this)
            lookupShareSessions().launchIn(this)
            lookupOrphanShareSessions().launchIn(this)
            lookupUselessFiles().launchIn(this)
        }
    }

    override val pageIds: Flow<List<Page.Id>>
        get() = easyScanDao.queryPageIds().distinctUntilChanged()

//    override fun queryPageStatus(pageId: Page.Id): Flow<PageStatus> =
//        easyScanDao.queryPageStatus(pageId).filterNotNull().distinctUntilChanged()

    override fun queryPageViewports(representative: String, preview: Boolean): Flow<List<PageViewport>> =
        easyScanDao
            .queryPageViewports(representative)
            .distinctUntilChanged()
            .map { list ->
                list.mapNotNull { (pageState, representation) ->
                    pagePictureState(pageState.page.id, preview)?.let { actualState ->
                        PageViewport(actualState, representation)
                    }
                }
            }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun queryPagePictureState(
        pageId: Page.Id,
        preview: Boolean,
        requiredStatus: Page.Status?
    ): Flow<PageState> = easyScanDao
        .queryPage(pageId)
        .distinctUntilChanged()
        .mapLatest {
            pagePictureState(pageId, preview, requiredStatus)
        }
        .filterNotNull()

    override fun insertPages(
        uriList: List<Uri>,
        startPageId: Page.Id,
        insertAfter: Boolean,
        callback: suspend EasyScanRepository.(List<Page.Id>) -> Unit
    ) {
        launch {
            // Load page settings
            val processing = context
                .userProcessingDataStore
                .data
                .catch { emit(EasyScanSettings.ProfileSerializer.defaultValue) }
                .first()

            val strongShadows = processing.strongShadows
            val profileType = when (processing.profile) {
                UserProcessing.ColorProfile.BITONAL -> RefineFeature.Profile.Type.Bitonal
                UserProcessing.ColorProfile.MONOCHROME -> RefineFeature.Profile.Type.Monochrome
                UserProcessing.ColorProfile.COLORED -> RefineFeature.Profile.Type.Colored
                else -> RefineFeature.Profile.Type.Original
            }

            // Read app settings
            val settings = context
                .appSettingsDataStore
                .data.catch { emit(EasyScanSettings.AppSettingsSerializer.defaultValue) }
                .first()

            // Load default paper size
            val paperProps = context
                .paperPropertiesDataStore
                .data
                .catch { emit(EasyScanSettings.PaperPropertiesSerializer.defaultValue) }
                .first()

            this@DefaultEasyScanRepository.callback(
                easyScanDao.insertPages(
                uriList,
                startPageId,
                true,
                ) { initialPage ->
                    // Setup defaults: Color processing, paper size, etc
                    initialPage.copy(
                        strongShadows = strongShadows,
                        profileType = profileType,
                        autoDetectOrientation = settings.autoDetectOrientation,
                        paper = Page.Paper.fromLong(paperProps.id),
                        paperOrientation = paperProps.orientation.toPageOrientation()
                    )
                }
            )
        }
    }

    private suspend fun loadPicture(imageFileId: DataFile.Id) =
        loadPicture(checkNotNull(easyScanDao.getDataFile(imageFileId)) {
            "Cannot get data file for id $imageFileId"
        })

    override fun checkPage(pageId: Page.Id, checked: Boolean, representative: String) {
        launch {
            easyScanDao.checkPages(RepresentationChecked(pageId, representative, checked))
        }
    }

    override fun checkAllPages(checked: Boolean, representative: String) {
        launch {
            easyScanDao.checkAllPages(checked, representative)
        }
    }

    override fun deleteCheckedPages(representative: String) {
        launch {
            easyScanDao.deleteCheckedPages(representative)
        }
    }

    override fun movePage(idFrom: Page.Id, idTo: Page.Id) {
        launch {
            easyScanDao.movePage(idFrom, idTo)
        }
    }

    override fun reorderPages(pages: List<Page.Id>) {
        launch {
            easyScanDao.reorderPages(pages)
        }
    }

    override fun deletePages(vararg pageId: Page.Id) {
        launch {
            easyScanDao.deletePages(*pageId)
        }
    }

    override fun rotatePage(pageId: Page.Id, clockwise: Boolean) {
        launch {
            easyScanDao.withPages(setOf(pageId), Page.Status.Initial) { page ->
                if (page.orientation.isDefined()) {
                    val newOrientation =
                        if (clockwise) {
                            page.orientation.rotateCW()
                        } else {
                            page.orientation.rotateCCW()
                        }
                    enqueuePageOrientation(page.id, newOrientation, explicitCropRotation = false)
                }
            }
        }
    }

    override fun queryPageProfile(pageId: Page.Id): Flow<PageProfile?> {
        return easyScanDao.queryPageProfile(pageId).distinctUntilChanged()
    }

    override fun setPageShadows(pageId: Page.Id, shadows: Boolean) {
        launch {
            easyScanDao.setPageShadows(pageId, shadows)

            // Save to settings
            context.userProcessingDataStore.updateData {
                it.toBuilder().setStrongShadows(shadows).build()
            }
        }
    }

    override fun setPageProfile(pageId: Page.Id, profile: RefineFeature.Profile.Type) {
        launch {
            easyScanDao.setPageProfile(pageId, profile)

            // Save to settings
            context.userProcessingDataStore.updateData {
                it.toBuilder().setProfile(
                    when (profile) {
                        RefineFeature.Profile.Type.Original -> UserProcessing.ColorProfile.ORIGINAL
                        RefineFeature.Profile.Type.Bitonal -> UserProcessing.ColorProfile.BITONAL
                        RefineFeature.Profile.Type.Monochrome -> UserProcessing.ColorProfile.MONOCHROME
                        RefineFeature.Profile.Type.Colored -> UserProcessing.ColorProfile.COLORED
                    }
                ).build()
            }
        }
    }

    override fun setPageOrientation(pageId: Page.Id, orientation: ScanOrientation) {
        enqueuePageOrientation(pageId, orientation, explicitCropRotation = true)
    }

    private fun enqueuePageOrientation(pageId: Page.Id, orientation: ScanOrientation, explicitCropRotation: Boolean) {
        enqueuePageEdit(pageId) {
            easyScanDao.setPageOrientation(pageId, orientation, explicitCropRotation)
        }
    }

    private val pageEdits = mutableMapOf<Page.Id, Job>()

    private fun enqueuePageEdit(pageId: Page.Id, edit: suspend () -> Unit) {
        synchronized(pageEdits) {
            val previous = pageEdits[pageId]
            val save = launch(start = CoroutineStart.LAZY) {
                previous?.join()
                edit()
            }
            pageEdits[pageId] = save
            save.invokeOnCompletion {
                synchronized(pageEdits) {
                    if (pageEdits[pageId] === save) pageEdits.remove(pageId)
                }
            }
            save.start()
        }
    }

    @Volatile
    internal var beforeCropWrite: (suspend (Page.Id) -> Unit)? = null

    override fun setPageCutout(
        pageId: Page.Id,
        cutout: ByteArray,
        orientation: ScanOrientation,
        rotated: Boolean,
        onSaved: (Result<Int>) -> Unit,
    ) {
        enqueuePageEdit(pageId) {
            val result = try {
                beforeCropWrite?.invoke(pageId)
                Result.success(ScanCutout(cutout).use { easyScanDao.setPageCutout(pageId, it, orientation, rotated) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                log.e("Cannot save crop for page ${pageId.id}: ${failure.message.orEmpty()}")
                Result.failure(failure)
            }
            withContext(Dispatchers.Main) { onSaved(result) }
            // Let this edit reach a terminal processing state before writing the next edit
            // for the same page. Different pages can still save independently.
            if (result.isSuccess) {
                queryViewerPage(pageId).first { it == null || it.status == Page.Status.Invalid || it.isFinished }
            }
        }
    }

    override fun queryViewerPage(pageId: Page.Id) = easyScanDao.queryViewerPage(pageId)

    override suspend fun isViewerFileAvailable(pageId: Page.Id, page: ViewerPage): Boolean {
        val file = page.file ?: return false
        val exists = withContext(Dispatchers.IO) { file.buildFile(pagesDir).isFile }
        if (!exists) easyScanDao.failMissingViewerFile(pageId, page, missingFileMessage)
        return exists
    }

    override suspend fun renderViewerBitmap(file: DataFile, orientation: ScanOrientation): Bitmap =
        renderOwnedPreview(
            acquire = { FileInputStream(file.buildFile(pagesDir)).use { ScanPicture.load(it) } },
            convert = { picture ->
                picture.createBitmap(
                    flags = ScanPicture.DISPLAY_BITMAP or ScanPicture.FIT_TO_TEXTURE or ScanPicture.FIT_TO_HARDWARE,
                    orientation = orientation,
                )
            },
        )

    override fun queryOriginalPicture(pageId: Page.Id): Flow<ScanPicture?> =
        easyScanDao
            .queryOriginalImage(pageId)
            .distinctUntilChanged()
            .map { imageSource ->
                imageSource?.let {
                    // This route reads the page's file directly rather than
                    // through the shared page-state resolver, so it has to
                    // recognise a missing file itself - otherwise the text
                    // screen would still die on a page every other screen
                    // already reports as failed.
                    val loaded = loadPicture(it.fileId)
                    if (loaded == null) {
                        failMissingFile(pageId)
                        return@let null
                    }

                    val oriented = loaded.withOrientation(it.orientation)
                    // withOrientation returns a new picture when the orientation
                    // differs; release the intermediate copy in that case
                    if (oriented !== loaded) {
                        loaded.close()
                    }
                    oriented
                }
            }

    override fun queryRecognitionLookup(pageId: Page.Id): Flow<RectF?> =
        easyScanDao.queryRecognitionLookup(pageId).distinctUntilChanged()

    override fun queryRecognitionProgress(pageId: Page.Id): Flow<Int> =
        easyScanDao.queryRecognitionProgress(pageId).map {
            // Mean null as -1
            it ?: -1
        }

    override fun queryOriginalText(pageId: Page.Id): Flow<ScanText> =
        easyScanDao
            .queryOriginalText(pageId)
            .map {
                it ?: ScanText()
            }

    override fun queryModifiedText(pageId: Page.Id): Flow<ScanText> =
        easyScanDao
            .queryModifiedText(pageId)
            .map {
                it ?: ScanText()
            }

    override fun queryRecognitionTask(pageId: Page.Id): Flow<Page.RecognitionTask> =
        easyScanDao
            .queryRecognitionTask(pageId)
            .mapNotNull {
                it?.task
            }

    override fun refreshRecognition(pageId: Page.Id, initialOnly: Boolean) {
        launch { easyScanDao.requestEditorRecognition(pageId, initialOnly) }
    }

    override fun cancelRecognition(pageId: Page.Id, generation: Long) {
        launch { easyScanDao.cancelEditorRecognition(pageId, generation) }
    }

    override fun deleteRecognition(pageId: Page.Id) {
        launch {
            easyScanDao.startRecognition(
                pageId,
                Page.RecognitionTask.Job.Clear,
                null,
                null,
            )
        }
    }

    override fun updateModifiedText(pageId: Page.Id, text: ScanText) {
       launch {
           easyScanDao.startRecognition(
               pageId,
               Page.RecognitionTask.Job.Modify,
               null,
               text,
           )
       }
    }

    override fun queryPagesHaveText(pages: List<Page.Id>): Flow<Boolean> =
        easyScanDao.queryPagesHaveText(pages).distinctUntilChanged()

    override fun queryPagesUnavailable(pages: List<Page.Id>): Flow<Boolean> =
        easyScanDao.queryPagesUnavailable(pages).distinctUntilChanged()

    override fun createShareSession(type: ShareSession.Type, pages: List<Page.Id>) {
        launch {
            easyScanDao.createNewShareSession(type, *pages.toTypedArray())
        }
    }

    override fun queryHasShareSessions(): Flow<Boolean> =
        easyScanDao.queryHasShareSessions().map { (it ?: 0) > 0 }

    override fun queryPagePaperSize(pageId: Page.Id): Flow<Page.Paper.Predefined> =
            easyScanDao
                .queryPagePaperSize(pageId)
                .distinctUntilChanged()
                .filterIsInstance()

    override fun queryPageOrientation(pageId: Page.Id): Flow<Page.Paper.Orientation> =
        easyScanDao
            .queryPagePaperOrientation(pageId)
            .filterNotNull()
            .distinctUntilChanged()

    override fun setPagePaper(
        pageId: Page.Id,
        paper: Page.Paper,
        paperOrientation: Page.Paper.Orientation
    ) {
        launch {
            easyScanDao.updatePagePaper(
                PagePaper(
                    PageId(pageId),
                    paper,
                    paperOrientation,
                )
            )

            // Save defaults
            context.paperPropertiesDataStore.updateData {
                it.toBuilder()
                    .setId(paper.toLong())
                    .setOrientation(paperOrientation.toStoredOrientation())
                    .build()
            }
        }
    }

    override fun ensurePageText(pageId: Page.Id, hasText: Boolean) {
        launch {
            easyScanDao.ensureRecognition(pageId, hasText)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun queryPagePreviews(pageIds: List<Page.Id>): Flow<List<EasyScanRepository.PageBitmap>> =
        easyScanDao
            .queryPages(pageIds)
            .filter { it.isNotEmpty() }
            .distinctUntilChanged()
            .mapLatest { list ->
                list.map { page ->
                    val pageStatus = pagePictureState(page.id, true)

                    if (pageStatus?.picture != null) {
                        val orientation = pageStatus.page.orientation
                        val bitmap = withContext(Dispatchers.IO) {
                            pageStatus.picture.createBitmap(
                                ScanPicture.DISPLAY_BITMAP or ScanPicture.FIT_TO_HARDWARE or ScanPicture.FIT_TO_TEXTURE,
                                orientation)
                        }

                        EasyScanRepository.PageBitmap(page.id, bitmap)
                    } else {
                        EasyScanRepository.PageBitmap(page.id, null)
                    }
                }

            }

    /**
     * Put paper configuration from [Page] to [ImageWriter]
     */
    private fun ImageWriter.setupPaperSize(page: Page) {
        when (page.paper) {
            is Page.Paper.Id ->
                throw IllegalStateException("Custom paper is not implemented yet")
            is Page.Paper.Predefined -> setupPaperSize(
                page.paper.size.toImageWriterSize(),
                page.paperOrientation.toImageWriterOrientation(),
            )
        }
    }

    companion object: Tag by AppTagger("DefaultEasyScanRepository") {
        private var instances = 0

        private const val PAGES_DIR = "easyscan/pages"
        private const val SHARE_DIR = "easyscan/share"

        // TODO: get it from settings
        private val previewSize = Size(640, 640)

        /**
         * Compute number of integer digits
         * e.g.
         * @return 4 for 1234
         */
        private fun numDigits(number: Int): Int {
            var length = 0
            var temp = 1
            while (temp <= number) {
                length++
                temp *= 10
            }

            return length
        }
    }
}

/**
 * The coroutine scope the repository runs its background work in: the IO
 * dispatcher, one supervisor job, and a handler that logs whatever a launched
 * task threw.
 *
 * The context is built once and kept. Assembling it on every read - which is
 * what a `coroutineContext` with a `get()` does - hands each `launch` a
 * supervisor of its own, so the work no longer shares a parent: cancelling
 * the scope stops nothing that is already running, and no launched task
 * shares a parent with any other.
 *
 * The scope is a class of its own rather than a few lines inside the
 * repository so that this contract can be checked on its own, without the
 * `Context` and the stores a repository needs.
 */
internal class RepositoryScope(errorHandler: CoroutineExceptionHandler) : CoroutineScope {
    override val coroutineContext: CoroutineContext =
        Dispatchers.IO + SupervisorJob() + errorHandler
}

internal suspend fun <Input : AutoCloseable, Bitmap> renderOwnedPreview(
    acquire: () -> Input,
    convert: (Input) -> Bitmap,
): Bitmap = withContext(Dispatchers.IO) { acquire().use(convert) }

/**
 * The SDK paper size a page's paper is written on.
 *
 * The app's list of paper sizes and the SDK's carry the same names, but the
 * two enums are declared in separate sources: matching them by position ties
 * the app to the order the SDK happens to declare them in today, and a size
 * inserted in the middle of the SDK's list would silently move every page
 * onto the wrong paper. Naming both sides costs one line each and turns that
 * into a compile error instead.
 */
internal fun Page.Paper.Predefined.Size.toImageWriterSize(): ImageWriter.Paper.Size =
    when (this) {
        Page.Paper.Predefined.Size.Letter -> ImageWriter.Paper.Size.Letter
        Page.Paper.Predefined.Size.Legal -> ImageWriter.Paper.Size.Legal
        Page.Paper.Predefined.Size.A3 -> ImageWriter.Paper.Size.A3
        Page.Paper.Predefined.Size.A4 -> ImageWriter.Paper.Size.A4
        Page.Paper.Predefined.Size.A5 -> ImageWriter.Paper.Size.A5
        Page.Paper.Predefined.Size.B4 -> ImageWriter.Paper.Size.B4
        Page.Paper.Predefined.Size.B5 -> ImageWriter.Paper.Size.B5
        Page.Paper.Predefined.Size.Executive -> ImageWriter.Paper.Size.Executive
        Page.Paper.Predefined.Size.US4x6 -> ImageWriter.Paper.Size.US4x6
        Page.Paper.Predefined.Size.US4x8 -> ImageWriter.Paper.Size.US4x8
        Page.Paper.Predefined.Size.US5x7 -> ImageWriter.Paper.Size.US5x7
        Page.Paper.Predefined.Size.COMM10 -> ImageWriter.Paper.Size.COMM10
        Page.Paper.Predefined.Size.BusinessCard -> ImageWriter.Paper.Size.BusinessCard
    }

/**
 * The SDK paper orientation a page is written with. Named rather than matched
 * by position, for the reason [toImageWriterSize] gives.
 */
internal fun Page.Paper.Orientation.toImageWriterOrientation(): ImageWriter.Paper.Orientation =
    when (this) {
        Page.Paper.Orientation.Auto -> ImageWriter.Paper.Orientation.Auto
        Page.Paper.Orientation.Portrait -> ImageWriter.Paper.Orientation.Portrait
        Page.Paper.Orientation.Landscape -> ImageWriter.Paper.Orientation.Landscape
    }

/**
 * The orientation a stored paper setting stands for.
 *
 * A settings file written by a later build can hold a value this one has no
 * name for; such a value reads as the default, which is the same thing an
 * absent setting does.
 */
internal fun PaperProperties.Orientation.toPageOrientation(): Page.Paper.Orientation =
    when (this) {
        PaperProperties.Orientation.AUTO -> Page.Paper.Orientation.Auto
        PaperProperties.Orientation.PORTRAIT -> Page.Paper.Orientation.Portrait
        PaperProperties.Orientation.LANDSCAPE -> Page.Paper.Orientation.Landscape
        PaperProperties.Orientation.UNRECOGNIZED -> Page.Paper.Orientation.Auto
    }

/**
 * The stored form of an orientation, as [toPageOrientation] reads it back.
 */
internal fun Page.Paper.Orientation.toStoredOrientation(): PaperProperties.Orientation =
    when (this) {
        Page.Paper.Orientation.Auto -> PaperProperties.Orientation.AUTO
        Page.Paper.Orientation.Portrait -> PaperProperties.Orientation.PORTRAIT
        Page.Paper.Orientation.Landscape -> PaperProperties.Orientation.LANDSCAPE
    }
