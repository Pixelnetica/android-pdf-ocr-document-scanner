package com.pixelnetica.easyscan.data

import android.graphics.RectF
import android.net.Uri
import androidx.room.*
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.scanning.RefineFeature
import com.pixelnetica.scanning.ScanCutout
import com.pixelnetica.scanning.ScanOrientation
import com.pixelnetica.scanning.ScanPicture
import com.pixelnetica.scanning.ScanText
import com.pixelnetica.support.Tag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// Partial page id. Don't confuse with Page.Id!
data class PageId(
    @Embedded(prefix = "page")
    val id: Page.Id,
) {
    // Simple access
    constructor(page: Page): this(page.id)
    val pageId get() = id.id
}


data class PageStatus(
    @Embedded
    val id: PageId,
    val status: Page.Status,
) {
    constructor(page: Page, status: Page.Status): this(PageId(page), status)
}

data class PageFailedStatus(
    @Embedded
    val pageStatus: PageStatus,
    val errorMessage: String
) {
    constructor(page: Page, errorMessage: String): this(PageStatus(page, Page.Status.Invalid), errorMessage)
}

data class PageInputStatus(
    @Embedded
    val pageStatus: PageStatus,
    val orientation: ScanOrientation,
    val initialUri: Uri?,
) {
    constructor(page: Page, orientation: ScanOrientation): this(
        PageStatus(page, Page.Status.Input),
        orientation,
        null,
    )
}

data class PageOriginalStatus(
    @Embedded
    val pageStatus: PageStatus,
    val cutout: ScanCutout,
    val undefinedCutout: Boolean,
    val resetCutout: Page.ResetCutout,
    val recognitionStatus: Int
    ) {
    constructor(
        page: Page,
        cutout: ScanCutout,
        undefinedCutout: Boolean,
    ) : this(
        PageStatus(page, Page.Status.Original),
        cutout,
        undefinedCutout,
        Page.ResetCutout.Reset,
        Page.RecognitionTask.Nothing,   // Clear recognition after each crop!
    )
}

data class PageInput(
    @Embedded
    val page: Page,
    @Relation(
        parentColumn = "pageId",
        entityColumn = "inputId",
    )
    val input: Input,

    @Ignore
    val picture: ScanPicture?,
) {
    // Room constructor
    constructor(page: Page, input: Input) : this(page, input, null)
}

data class PageOriginal(
    @Embedded
    val page: Page,
    @Relation(
        parentColumn = "pageId",
        entityColumn = "originalId",
    )
    val original: Original,
)

data class PagePending(
    @Embedded
    val page: Page,
    @Relation(
        parentColumn = "pageId",
        entityColumn = "originalId",
    )
    val original: Original,
    @Relation(
        parentColumn = "pageId",
        entityColumn = "pendingId",
    )
    val pending: Pending?,  // nullable for compatibility with previous database

    @Ignore
    val picture: ScanPicture?,
) {
    constructor(page: Page, original: Original, pending: Pending?) :
            this(page, original, pending, null)
}

data class PageComplete(
    @Embedded
    val page: Page,
    @Relation(
        parentColumn = "pageId",
        entityColumn = "completeId",
    )
    val complete: Complete,

    @Ignore
    val picture: ScanPicture? = null,
) {
    constructor(page: Page, complete: Complete):
            this(page, complete, null)

}

data class RepresentationChecked(
    val representationId: Page.Id,
    val representative: String,
    val checked: Boolean,
)

data class PageOrder(
    @Embedded
    val id: PageId,
    val orderIndex: Int,
) {
    constructor(pageId: Page.Id, orderIndex: Int): this(PageId(pageId), orderIndex)
    val pageId get () = id.id
}

data class PageOrientation(
    @Embedded
    val id: PageId,
    val orientation: ScanOrientation,
) {
    constructor(pageId: Page.Id, orientation: ScanOrientation): this(PageId(pageId), orientation)
}

data class DetectedOrientation(
    @Embedded
    val id: PageId,
    val orientation: ScanOrientation,
    val autoDetectOrientation: Boolean,
) {
    constructor(pageId: Page.Id, orientation: ScanOrientation): this(PageId(pageId), orientation, false)
}

data class PageProfile(
    @Embedded
    val id: PageId,
    val strongShadows: Boolean,
    val profileType: RefineFeature.Profile.Type
)

data class PageStrongShadows(
    @Embedded
    val id: PageId,
    val strongShadows: Boolean,
) {
    constructor(pageId: Page.Id, strongShadows: Boolean):
            this(PageId(pageId), strongShadows)
}

data class PageProfileType(
    @Embedded
    val id: PageId,
    val profileType: RefineFeature.Profile.Type,
) {
    constructor(pageId: Page.Id, profileType: RefineFeature.Profile.Type):
            this(PageId(pageId), profileType)
}

data class PageCutout(
    @Embedded
    val id: PageId,
    val resetCutout: Page.ResetCutout,
    val cutout: ScanCutout?,
    val orientation: ScanOrientation,
) {
    constructor(pageId: Page.Id, cutout: ScanCutout?, orientation: ScanOrientation):
            this(PageId(pageId), Page.ResetCutout.Setup, cutout, orientation)
}

data class PagePaper(
    @Embedded
    val id: PageId,
    @ColumnInfo(name = "paperSizeId")
    val paper: Page.Paper,
    val paperOrientation: Page.Paper.Orientation,
)

/**
 * List files
 */
@DatabaseView(
    """
        SELECT fileId FROM DataFile WHERE fileId NOT IN
        (
            SELECT inputImageFileId FROM Input UNION
            SELECT inputPreviewFileId FROM Input UNION
            SELECT originalImageFileId FROM Original UNION
            SELECT originalPreviewFileId FROM Original UNION
            SELECT pendingImageFileId FROM Pending UNION
            SELECT pendingPreviewFileId FROM Pending UNION
            SELECT completeImageFileId FROM Complete UNION
            SELECT completePreviewFileId FROM Complete UNION
            SELECT outputFileId FROM Output
        )
    """
)
data class UselessFile(
    @Embedded(prefix = "file")
    val id: DataFile.Id,
)

@DatabaseView(
    """
    SELECT * FROM Page 
        LEFT JOIN Input ON pageId=inputId 
        LEFT JOIN Original ON pageId=originalId
        LEFT JOIN Pending ON pageId=pendingId
        LEFT JOIN Complete ON pageId=completeId
        LEFT JOIN Output ON pageId=outputId
        LEFT JOIN Recognition ON pageId=recognitionId
    """
)
data class PageState(
    @Embedded
    val page: Page,
    @Embedded
    val input: Input?,
    @Embedded
    val original: Original?,
    @Embedded
    val pending: Pending?,
    @Embedded
    val complete: Complete?,
    @Embedded
    val output: Output?,
    @Embedded
    val recognition: Recognition?,
    @Ignore
    val picture: ScanPicture?,
) {
    // Room constructor
    constructor(
        page: Page,
        input: Input?,
        original: Original?,
        pending: Pending?,
        complete: Complete?,
        output: Output?,
        recognition: Recognition?) :
            this(page, input, original, pending, complete, output, recognition, null)
}


/**
 * Page State plus optional Representative
 */
data class PageViewport(
    @Embedded
    val state: PageState,
    @Embedded
    val representation: Representation?
)

/**
 * Partial update recognised text
 */
sealed class RecognizedText(
    @Embedded(prefix = "text")
    val id: Page.Id) {

    // Cancel recognition
    class Cancelled(id: Page.Id): RecognizedText(id)

    class Cleared(id: Page.Id): RecognizedText(id)

    // Update only modified text
    class Modified(
        id: Page.Id,
        val modified: ScanText,
    ): RecognizedText(id)


    data object Undefined: RecognizedText(Page.Id.Undefined)
}

class PageRecognitionTask(
    @Embedded
    val id: PageId,
    @Embedded(prefix = "recognition")
    val task: Page.RecognitionTask
) {
    constructor(pageId: Page.Id, task: Page.RecognitionTask): this(PageId(pageId), task)
}

/**
 * To get image file with specified orientation
 */
data class ImageSource(
    @Embedded(prefix = "file")
    val fileId: DataFile.Id,
    val orientation: ScanOrientation,
)

data class ShareSessionId(
    @Embedded(prefix = "shareSession")
    val id: ShareSession.Id
)

@DatabaseView(
    """
        SELECT * 
            FROM ShareItem
            INNER JOIN Page ON ShareItem.sharePageId = Page.pageId
            INNER JOIN Complete ON ShareItem.sharePageId = Complete.completeId
            INNER JOIN Output ON ShareItem.sharePageId = Output.outputId
            LEFT JOIN Text ON ShareItem.sharePageId = Text.textId
        WHERE Page.status = 'Output' AND (Page.recognitionStatus < 2 OR
            (Page.recognitionStatus % 2 = 1 AND Page.recognitionJob = 'Recognize'))
    """
)
data class ShareItemState(
    @Embedded
    val item: ShareItem,

    @Embedded
    val page: Page,

    @Embedded
    val complete: Complete,

    @Embedded
    val output: Output,

    @Embedded
    val text: Text?,

    @Ignore
    val picture: ScanPicture?
) {
    constructor(item: ShareItem, page: Page, complete: Complete, output: Output, text: Text?) :
            this(item, page, complete, output, text, null)
}

@DatabaseView(
    """
        SELECT shareSessionId AS pendingShareSessionId, COUNT(pageId) AS pendingCount
        FROM ShareSession
            INNER JOIN (SELECT shareItemId, sharePageId FROM ShareItem) ON shareSessionId = shareItemId
            LEFT JOIN Page ON sharePageId = pageId AND (status != 'Output' OR
                (recognitionStatus > 1 AND (recognitionStatus % 2 != 1 OR recognitionJob != 'Recognize')))
        GROUP BY shareSessionId
        """
)
data class PendingShares(
    @Embedded("pendingShareSession")
    val id: ShareSession.Id,

    val pendingCount: Int,
)

data class ShareSessionItems(
    @Embedded
    val session: ShareSession,

    @Relation(
        entity = ShareItemState::class,
        parentColumn = "shareSessionId",
        entityColumn = "shareItemId",
    )
    val items: List<ShareItemState>
)

data class ViewerPage(
    val status: Page.Status,
    val revision: Int,
    val orientation: ScanOrientation,
    @Embedded val file: DataFile?,
) {
    val isFinished get() = status.isAtLeast(Page.Status.Complete)
}

@Dao
interface EasyScanDao {

    // Working with data files
    @Insert
    suspend fun insertDataFile(dataFile: DataFile): Long

    @Update
    suspend fun updateDataFile(dataFile: DataFile)

    @Transaction
    suspend fun createDataFile(block: suspend (fileId: DataFile.Id) -> DataFile): DataFile {
        // Insert empty entry
        val fileId = DataFile.Id(insertDataFile(DataFile.Empty))
        val dataFile = block(fileId).copy(id = fileId)
        updateDataFile(dataFile)
        return dataFile
    }

    @Query(
        """
        SELECT * FROM DataFile WHERE fileId=:fileId
        """
    )
    suspend fun getDataFile(fileId: DataFile.Id): DataFile?

    @Query(
        """
            DELETE FROM DataFile WHERE fileId IN (SELECT fileId FROM UselessFile)
        """
    )
    suspend fun clearUselessFiles()

    @Query(
        """
            SELECT * FROM DataFile
        """
    )
    fun queryDataFiles(): Flow<List<DataFile>>

    /**
     * The referenced paths as they stand right now.
     *
     * The observable query above delivers a snapshot that was current when it
     * was emitted; anything deciding whether a file on disk is still wanted
     * needs the paths as of the moment it asks. Deliberately not a transaction:
     * it is read while file housekeeping holds its lock, and a page write
     * waiting for that same lock must be able to take it and open its own
     * transaction afterwards.
     */
    @Query(
        """
            SELECT path FROM DataFile
        """
    )
    suspend fun getDataFilePaths(): List<String>

    @Insert
    suspend fun insertPage(page: Page): Long

    @Query(
        """
            SELECT * FROM Page WHERE pageId == :pageId LIMIT 1
        """
    )
    fun queryPage(pageId: Page.Id): Flow<Page?>

    @Query(
        """
        SELECT status, statusCount AS revision, orientation, DataFile.*
        FROM PageState
        LEFT JOIN DataFile ON fileId = CASE status
            WHEN 'Input' THEN inputImageFileId
            WHEN 'Original' THEN originalImageFileId
            WHEN 'Pending' THEN pendingImageFileId
            WHEN 'Complete' THEN completeImageFileId
            WHEN 'Output' THEN completeImageFileId
        END
        WHERE pageId = :pageId LIMIT 1
        """
    )
    fun queryViewerPage(pageId: Page.Id): Flow<ViewerPage?>

    @Query(
        """
            SELECT * FROM Page WHERE pageId IN (:pageIds)
        """
    )
    fun queryPages(pageIds: List<Page.Id>): Flow<List<Page>>

    @Query(
        """
            SELECT * FROM Page WHERE status == :status LIMIT 1
        """
    )
    fun queryPagesWithStatus(status: Page.Status): Flow<List<Page>>

    @Update(entity = Page::class)
    suspend fun updatePageStatus(pageStatus: PageStatus)

    @Update(entity = Page::class)
    suspend fun updatePageInput(item: PageInputStatus)

    @Update(entity = Page::class)
    suspend fun updatePageOriginal(item: PageOriginalStatus)

    @Update(entity = Page::class)
    suspend fun failedPage(pageFailedStatus: PageFailedStatus)

    @Update(entity = Page::class)
    suspend fun updatePageOrientation(pageOrientation: PageOrientation)

    @Update(entity = Page::class)
    suspend fun updatePageDetectedOrientation(detectedOrientation: DetectedOrientation)

    @Transaction
    suspend fun setPageOrientation(pageId: Page.Id, orientation: ScanOrientation, explicitCropRotation: Boolean) {
        val previous = getPage(pageId, Page.Status.entries.toSet()) ?: return
        if (previous.orientation == orientation && !explicitCropRotation) return
        if (previous.orientation != orientation) invalidateRecognition(pageId)
        if (explicitCropRotation) {
            updatePageDetectedOrientation(DetectedOrientation(pageId, orientation))
        } else {
            updatePageOrientation(PageOrientation(pageId, orientation))
        }
        // Rebuild output when orientation is changes
        ensurePageStatus(pageId, Page.Status.Complete)
    }

    @Query(
        """
            SELECT pageId FROM Page ORDER BY orderIndex
        """
    )
    fun queryPageIds(): Flow<List<Page.Id>>

    @Query(
        """
            SELECT * FROM PageState 
            LEFT JOIN Representation ON pageId = representationId AND representative = :representative
            ORDER BY orderIndex
        """
    )
    fun queryPageViewports(representative: String): Flow<List<PageViewport>>

    @Query(
        """
            SELECT * FROM PageState
            WHERE pageId = :pageId
            LIMIT 1
        """
    )
    suspend fun getPageState(pageId: Page.Id): PageState?

    @Transaction
    suspend fun getPagePictureState(
        pageId: Page.Id,
        preview: Boolean,
        requiredStatus: Page.Status? = null,
        loader: suspend (DataFile) -> ScanPicture?,
        missingFileMessage: String,
        )
    : PageState? =
        getPageState(pageId)?.let { pageState: PageState ->
            with(pageState) {
                // A page already known to be unusable stays unusable, whatever
                // the caller asks for. Screens that request a particular status
                // - the crop screen always asks for the input - would otherwise
                // reach straight past the recorded failure and open the same
                // missing file again.
                val effectiveStatus =
                    if (page.status == Page.Status.Invalid)
                        Page.Status.Invalid
                    else
                        requiredStatus ?: page.status

                when (effectiveStatus) {
                    Page.Status.Invalid, Page.Status.Initial ->
                        null

                    Page.Status.Input ->
                        if (preview)
                            input?.inputPreviewFileId
                        else
                            input?.inputImageFileId

                    Page.Status.Original ->
                        if (preview)
                            original?.originalPreviewFileId
                        else
                            original?.originalImageFileId

                    Page.Status.Pending ->
                        if (preview)
                            pending?.pendingPreviewFileId
                        else
                            pending?.pendingImageFileId

                    Page.Status.Complete ->
                        if (preview)
                            complete?.completePreviewFileId
                        else
                            complete?.completeImageFileId

                    Page.Status.Output ->
                        // Return complete images for the output by default.
                        if (requiredStatus == null) {
                            if (preview)
                                complete?.completePreviewFileId
                            else
                                complete?.completeImageFileId
                        } else {
                            output?.outputFileId
                        }

                }?.let { id: DataFile.Id ->
                    checkNotNull(getDataFile(id)) {
                        val previewMsg =
                            if (preview)
                                "preview"
                            else
                                "picture"
                        "Data file is missing for $previewMsg of page ${page.id} with status ${page.status.name}"
                    }
                }?.let { dataFile: DataFile ->
                    loader(dataFile)?.let { picture ->
                        pageState.copy(picture = picture)
                    } ?: run {
                        // The row survived but its image file did not. Record
                        // that against the page so it stays failed after a
                        // restart, and hand the caller the page as it now is -
                        // this very emission has to read as failed, or the
                        // screen that asked would try to draw a picture that
                        // does not exist.
                        failedPage(PageFailedStatus(page, missingFileMessage))
                        pageState.copy(
                            page = page.copy(
                                status = Page.Status.Invalid,
                                errorMessage = missingFileMessage,
                            ),
                            picture = null,
                        )
                    }
                } ?: pageState
            }
        }

    @Query(
        """
        SELECT * FROM Page WHERE status='Initial'
        """
    )
    fun queryInitialPages(): Flow<List<Page>>

    @Transaction
    @Query(
        """
        SELECT * FROM Page WHERE status='Input'
        """
    )
    fun queryPageInputs(): Flow<List<PageInput>>

    @Transaction
    @Query(
        """
            SELECT * FROM Page WHERE status='Original'
        """
    )
    fun queryPageOriginals(): Flow<List<PageOriginal>>

    @Transaction
    @Query(
        """
            SELECT * FROM Page WHERE status='Pending'
        """
    )
    fun queryPendingPages(): Flow<List<PagePending>>

    @Transaction
    @Query(
        """
            SELECT * FROM Page WHERE status='Complete'
        """
    )
    fun queryPageCompletes(): Flow<List<PageComplete>>

    @Transaction
    @Query(
        """
            SELECT * FROM Page WHERE status IN ('Complete', 'Output') AND recognitionStatus > 1
        """
    )
    fun queryRecognitionTasks(): Flow<List<PageComplete>>

    @Query(
        """
        SELECT * from Page WHERE pageId=:pageId AND status IN (:requiredStatus)
        """
    )
    suspend fun getPage(pageId: Page.Id, requiredStatus: Set<Page.Status>): Page?

    @Query(
        """
            SELECT pageId FROM Page
        """
    )
    suspend fun getAllPages(): List<PageId>

    @Query(
        """
            SELECT pageId, orderIndex FROM Page ORDER BY orderIndex
        """
    )
    suspend fun getPageOrders(): List<PageOrder>

    @Transaction
    suspend fun withPages(pageIds: Set<Page.Id>, requiredStatus: Page.Status, block: suspend EasyScanDao.(Page) -> Unit) {
        pageIds.mapNotNull { getPage(it, requiredStatus.required()) }.forEach {
            this@EasyScanDao.block(it)
        }
    }

    @Upsert
    suspend fun insertInput(input: Input)

    @Upsert
    suspend fun insertOriginal(original: Original)

    @Upsert
    suspend fun insertPending(pending: Pending)

    @Upsert
    suspend fun insertComplete(complete: Complete)

    @Upsert
    suspend fun insertOutput(output: Output)

    @Query(
        """
            SELECT COALESCE(MAX(orderIndex), -1) FROM Page
        """
    )
    suspend fun getTopOrder(): Int

    @Query(
        """
            SELECT orderIndex FROM Page WHERE pageId = :pageId
        """
    )
    suspend fun getPageOrder(pageId: Page.Id): Int

    @Query(
        """
            UPDATE Page SET orderIndex = orderIndex + :count WHERE orderIndex >= :start
        """
    )
    suspend fun offsetPageOrder(start: Int, count: Int)

    @Update(entity = Page::class)
    suspend fun setPageOrder(order: PageOrder)

    @Transaction
    suspend fun insertPages(
        uriList: List<Uri>,
        startPageId: Page.Id,
        insertAfter: Boolean,
        transform: suspend (page: Page) -> Page = { it }
    ): List<Page.Id> {
        val start = when (startPageId) {
            Page.Id.Undefined ->
                if (insertAfter) {
                    // Insert to tail
                    getTopOrder() + 1
                } else {
                    // insert to head
                    0
                }

            else -> getPageOrder(startPageId).let {
                if (insertAfter) {
                    it + 1
                } else {
                    it
                }
            }
        }

        // Reorder all next pages
        offsetPageOrder(start, uriList.size)

        return uriList.mapIndexed { index, uri ->
            Page.Id(
                insertPage(
                    transform(
                        Page(
                            Page.Id.Initial,
                            Page.Status.Initial,
                            uri,
                            start + index,
                        )
                    )
                )
            )
        }
    }

    @Transaction
    suspend fun movePage(idFrom: Page.Id, idTo: Page.Id) {
        // Must be equal
        // list.add(indexTo, list.removeAt(indexFrom))
        val orderTo = getPageOrder(idTo)
        offsetPageOrder(orderTo, 1)

        setPageOrder(PageOrder(idFrom, orderTo))
        reorderPages()
    }

    @Transaction
    suspend fun reorderPages() {
        // Skip page index holes
        reorderPages(getPageOrders().map { it.pageId })
    }

    @Transaction
    suspend fun reorderPages(pages: List<Page.Id>) {
        pages.forEachIndexed { index, id ->
            setPageOrder(PageOrder(id, index))
        }
    }

    @Upsert(entity = Representation::class)
    suspend fun checkPages(vararg checked: RepresentationChecked)

    @Transaction
    suspend fun checkAllPages(checked: Boolean, representative: String) {
        val checkedPages = getAllPages().map {
            RepresentationChecked(it.id, representative, checked)
        }
        checkPages(*checkedPages.toTypedArray())
    }

    @Query(
        """
            DELETE FROM Page WHERE pageId IN 
            (SELECT representationId FROM Representation WHERE checked != 0 AND representative=:representative)
        """
    )
    suspend fun deleteCheckedPagesInternal(representative: String)

    @Transaction
    suspend fun deleteCheckedPages(representative: String) {
        deleteCheckedPagesInternal(representative)
        reorderPages()
    }

    @Delete(entity = Page::class)
    suspend fun deletePage(pageId: PageId)

    @Transaction
    suspend fun deletePages(vararg pageIds: Page.Id) {
        pageIds.forEach {
            deletePage(PageId(it))
        }

        reorderPages()
    }

    @Query(
        """
            SELECT pageId, strongShadows, profileType FROM Page WHERE pageId = :pageId LIMIT 1
        """
    )
    fun queryPageProfile(pageId: Page.Id): Flow<PageProfile?>

    @Update(entity = Page::class)
    fun setPageShadows(pageStrongShadows: PageStrongShadows)

    @Update(entity = Page::class)
    fun setPageProfile(pageProfileType: PageProfileType)

    /**
     * Change page status to lower than current.
     */
    @Query(
        """
            UPDATE Page SET status = :requiredStatus, statusCount=statusCount+1
            WHERE pageId = :pageId AND status IN (:expectedStatus)
        """
    )
    suspend fun ensurePageStatus(pageId: Page.Id, requiredStatus: Page.Status, expectedStatus: Set<Page.Status>)

    suspend fun ensurePageStatus(pageId: Page.Id, status: Page.Status) =
        ensurePageStatus(pageId, status, status.expected())

    @Transaction
    suspend fun setPageShadows(pageId: Page.Id, shadows: Boolean) {
        val previous = getPage(pageId, Page.Status.entries.toSet()) ?: return
        val task = previous.recognitionTask
        task.modifiedText?.close()
        if (previous.strongShadows == shadows) return
        settleRecognition(pageId, task.hasSavedText)
        setPageShadows(PageStrongShadows(pageId, shadows))
        ensurePageStatus(pageId, Page.Status.Pending)
    }

    @Transaction
    suspend fun setPageProfile(pageId: Page.Id, profileType: RefineFeature.Profile.Type) {
        val previous = getPage(pageId, Page.Status.entries.toSet()) ?: return
        if (previous.profileType == profileType) return
        settleRecognition(pageId, previous.recognitionTask.hasSavedText)
        setPageProfile(PageProfileType(pageId, profileType))
        ensurePageStatus(pageId, Page.Status.Pending)
    }

    @Update(entity = Page::class)
    suspend fun updatePageCutout(pageCutout: PageCutout)

    @Transaction
    suspend fun setPageCutout(
        pageId: Page.Id, cutout: ScanCutout, orientation: ScanOrientation, rotated: Boolean,
    ): Int {
        val page = checkNotNull(getPage(pageId, Page.Status.Input.required()))
        if (page.cutout == cutout && page.orientation == orientation && !rotated) return page.statusCount
        invalidateRecognition(pageId)
        updatePageCutout(PageCutout(pageId, cutout, orientation))
        if (rotated) updatePageDetectedOrientation(DetectedOrientation(pageId, orientation))
        ensurePageStatus(pageId, Page.Status.Input)
        return checkNotNull(getPage(page.id, Page.Status.Input.required())).statusCount
    }

    @Transaction
    suspend fun failMissingViewerFile(pageId: Page.Id, expected: ViewerPage, message: String) {
        if (queryViewerPage(pageId).first() == expected) {
            getPage(pageId, setOf(expected.status))?.let { failedPage(PageFailedStatus(it, message)) }
        }
    }

    @Query(
        """
            SELECT * FROM Text WHERE textId = :pageId
        """
    )
    suspend fun getPageText(pageId: Page.Id): Text?

    @Upsert
    suspend fun storeText(text: Text)

    @Query("""
        SELECT Text.recognitionId AS resultId, Text.recognitionProfile, Text.recognitionShadows,
            Complete.completedProfile, Complete.completedShadows, Complete.completeImageFileId AS completedImage,
            COALESCE(Text.acknowledgedProfiles, 0) AS acknowledgedProfiles, Page.recognitionStatus, Page.status,
            CASE WHEN Page.recognitionStatus > 1 AND Page.recognitionJob = 'Recognize'
                THEN Page.recognitionGeneration END AS activeRecognitionGeneration
        FROM Page LEFT JOIN Text ON Page.pageId = Text.textId
        LEFT JOIN Complete ON Page.pageId = Complete.completeId
        WHERE Page.pageId = :pageId
    """)
    fun queryTextProfile(pageId: Page.Id): Flow<TextProfile?>

    @Query("""
        UPDATE Text SET acknowledgedProfiles = acknowledgedProfiles | :flag
        WHERE textId = :pageId AND recognitionId = :resultId
          AND EXISTS (SELECT 1 FROM Complete WHERE completeId = :pageId AND completeImageFileId = :imageId)
    """)
    suspend fun acknowledgeTextProfile(pageId: Page.Id, resultId: String, imageId: Long, flag: Int)

    @Transaction
    suspend fun saveTextDraft(pageId: Page.Id, resultId: String?, modified: ScanText): Boolean {
        val current = queryTextProfile(pageId).first() ?: return false
        if (!current.hasSavedText || current.resultId != resultId) return false
        updateText(RecognizedText.Modified(pageId, modified))
        if (current.busy) settleRecognition(pageId, true)
        return true
    }

    @Transaction
    suspend fun requestEditorRecognition(pageId: Page.Id, initialOnly: Boolean = false) {
        val current = queryTextProfile(pageId).first() ?: return
        if (!current.canRefresh || (initialOnly && current.recognitionStatus != Page.RecognitionTask.Nothing)) return
        startRecognition(pageId, Page.RecognitionTask.Job.Recognize, null, null)
    }

    @Transaction
    suspend fun cancelEditorRecognition(pageId: Page.Id, generation: Long) {
        val current = queryTextProfile(pageId).first() ?: return
        if (current.activeRecognitionGeneration != generation) return
        startRecognition(pageId, Page.RecognitionTask.Job.Cancel, null, null)
    }

    @Query("DELETE FROM Text WHERE textId = :pageId")
    suspend fun deleteText(pageId: Page.Id)

    @Query("SELECT * FROM Complete WHERE completeId = :pageId")
    suspend fun getComplete(pageId: Page.Id): Complete?

    // Update only modified text
    @Update(entity = Text::class)
    suspend fun updateText(modified: RecognizedText.Modified)

    // Update both original and modified
    @Upsert
    suspend fun updateRecognition(progress: Recognition)

    @Update(entity = Page::class)
    suspend fun updatePageRecognitionTask(pageRecognitionTask: PageRecognitionTask)

    @Transaction
    suspend fun settleRecognition(pageId: Page.Id, ready: Boolean) {
        val task = queryRecognitionTask(pageId).first()?.task ?: return
        task.modifiedText?.close()
        updatePageRecognitionTask(PageRecognitionTask(pageId,
            Page.RecognitionTask(ready).copy(generation = task.generation + 1)))
        updateRecognition(Recognition(pageId))
    }

    @Transaction
    suspend fun invalidateRecognition(pageId: Page.Id) {
        deleteText(pageId)
        settleRecognition(pageId, false)
    }

    suspend fun ownsRecognition(request: PageComplete): Boolean {
        val page = getPage(request.page.id, Page.Status.Complete.required()) ?: return false
        val task = page.recognitionTask
        return try {
            task.isPending && task.generation == request.page.recognitionTask.generation &&
                getComplete(page.id)?.completeImageFileId == request.complete.completeImageFileId &&
                page.orientation == request.page.orientation
        } finally {
            task.modifiedText?.close()
        }
    }

    @Transaction
    suspend fun commitRecognitionProgress(request: PageComplete, progress: Recognition) {
        if (ownsRecognition(request)) updateRecognition(progress)
    }

    @Transaction
    suspend fun finishRecognition(request: PageComplete, result: ScanText?): Boolean {
        if (!ownsRecognition(request)) return false
        val page = request.page
        val task = page.recognitionTask
        var ready = task.hasSavedText
        when (task.job) {
            Page.RecognitionTask.Job.Cancel -> Unit
            Page.RecognitionTask.Job.Clear -> {
                deleteText(page.id)
                ready = false
            }
            Page.RecognitionTask.Job.Modify -> {
                if (ready) updateText(RecognizedText.Modified(page.id, checkNotNull(task.modifiedText)))
            }
            Page.RecognitionTask.Job.Recognize -> {
                if (result?.isTextReady == true) {
                    storeText(Text(page.id, result, result, request.complete.completedProfile,
                        java.util.UUID.randomUUID().toString(), recognitionShadows = request.complete.completedShadows))
                    ready = true
                } else if (!ready && result?.isReady == true) {
                    // Preserve the terminal empty result for an initial OCR attempt.
                    storeText(Text(page.id, result, result))
                    ready = true
                }
            }
        }
        settleRecognition(page.id, ready)
        return true
    }

    @Query(
        """
            SELECT originalImageFileId as fileId, orientation 
                FROM Page INNER JOIN Original ON pageId = originalId 
                WHERE pageId = :pageId AND status IN (:availableStatus)
                LIMIT 1
        """
    )
    fun queryOriginalImage(pageId: Page.Id, availableStatus: Set<Page.Status>): Flow<ImageSource?>

    fun queryOriginalImage(pageId: Page.Id) =
        queryOriginalImage(pageId, Page.Status.Original.required())

    @Query(
        """
            SELECT lookup FROM Recognition WHERE recognitionId = :pageId LIMIT 1
        """
    )
    fun queryRecognitionLookup(pageId: Page.Id): Flow<RectF?>

    @Query(
        """
            SELECT progress FROM Recognition WHERE recognitionId = :pageId LIMIT 1
        """
    )
    fun queryRecognitionProgress(pageId: Page.Id): Flow<Int?>

    @Query(
        """
            SELECT Text.original 
                FROM Page INNER JOIN Text ON pageId = textId 
                AND textId = :pageId AND recognitionStatus % 2 = 1
            LIMIT 1
        """
    )
    fun queryOriginalText(pageId: Page.Id): Flow<ScanText?>

    @Query(
        """
            SELECT Text.modified 
                FROM Page INNER JOIN Text ON pageId = textId 
                AND textId = :pageId AND recognitionStatus % 2 = 1
            LIMIT 1
        """
    )
    fun queryModifiedText(pageId: Page.Id): Flow<ScanText?>

    @Query(
        """
            SELECT 
                pageId,
                recognitionStatus,
                recognitionJob,
                recognitionLanguages,
                recognitionModifiedText,
                recognitionGeneration
        FROM Page WHERE pageId = :pageId
        """
    )
    fun queryRecognitionTask(pageId: Page.Id): Flow<PageRecognitionTask?>

    /**
     * Setup recognition job
     */
    @Query(
        """
            UPDATE Page SET 
                recognitionJob = :job,
                recognitionLanguages = :languages,
                recognitionModifiedText = :modified,
                recognitionStatus = recognitionStatus % 2 + 2,
                recognitionGeneration = recognitionGeneration + 1
            WHERE pageId = :pageId
        """
    )
    suspend fun startRecognition(pageId: Page.Id, job: Page.RecognitionTask.Job, languages: String?, modified: ScanText?)

    @Query(
        """
            SELECT recognitionStatus FROM Page WHERE pageId = :pageId
        """
    )
    suspend fun getRecognitionStatus(pageId: Page.Id): Int?

    @Transaction
    suspend fun ensureRecognition(pageId: Page.Id, hasText: Boolean) {
        val status = getRecognitionStatus(pageId)
        if (status != null) {
            val pageHasText = status > 0
            when {
                // Need recognition
                hasText && !pageHasText ->
                    startRecognition(
                        pageId,
                        Page.RecognitionTask.Job.Recognize,
                        null,
                        null,
                    )

                // Need to clear text
                !hasText && pageHasText ->
                    startRecognition(
                        pageId,
                        Page.RecognitionTask.Job.Clear,
                        null,
                        null,
                    )
            }
        }
    }

    @Query(
        """
            SELECT COUNT(pageId) > 0 FROM Page WHERE pageId IN (:pages) AND recognitionStatus > 0
        """
    )
    fun queryPagesHaveText(pages: List<Page.Id>): Flow<Boolean>

    /** How many pages a share session was asked for, usable or not. */
    @Query(
        """
            SELECT COUNT(sharePageId) FROM ShareItem WHERE shareItemId = :sessionId
        """
    )
    suspend fun getShareItemCount(sessionId: ShareSession.Id): Int

    /** Whether any of these pages has lost the image it would be exported from. */
    @Query(
        """
            SELECT COUNT(pageId) > 0 FROM Page WHERE pageId IN (:pages) AND status = 'Invalid'
        """
    )
    fun queryPagesUnavailable(pages: List<Page.Id>): Flow<Boolean>

    @Insert
    suspend fun insertShareSession(session: ShareSession): Long

    @Delete(entity = ShareSession::class)
    suspend fun deleteShareSession(sessionId: ShareSessionId)

    suspend fun deleteShareSession(sessionId: ShareSession.Id) =
        deleteShareSession(ShareSessionId(sessionId))

    @Query(
        """
            SELECT COUNT(shareSessionId) FROM ShareSession 
            WHERE NOT EXISTS (
                SELECT DISTINCT shareItemId FROM ShareItem WHERE ShareSession.shareSessionId = ShareItem.shareItemId
            )
        """
    )
    fun queryOrphanShareSessions(): Flow<Int>

    @Query(
        """
            DELETE FROM ShareSession
            WHERE NOT EXISTS (
                SELECT shareItemId FROM ShareItem WHERE ShareSession.shareSessionId = ShareItem.shareItemId 
            )
        """
    )
    fun deleteOrphanShareSessions()

    @Insert
    suspend fun insertShareItem(item: ShareItem)

    @Transaction
    suspend fun createNewShareSession(type: ShareSession.Type, vararg pages: Page.Id) {
        val sessionId = ShareSession.Id(insertShareSession(
            ShareSession(
                ShareSession.Id.Initial,
                type,
            ))
        )

        pages.forEachIndexed { index, pageId ->
            insertShareItem(
                ShareItem(
                    sessionId,
                    index,
                    pageId,
                )
            )
        }
    }

    /**
     * Sessions whose pages have all finished, and are therefore ready to write.
     *
     * A page whose image file has gone missing is marked invalid and never
     * reaches the finished state, so counting it as "still working" would keep
     * its session waiting for something that is never going to happen - and
     * the share dialog waiting with it. Such a page is excluded from the
     * readiness question instead, so the session is reached rather than
     * stranded. Reaching it is not the same as exporting it: the writer sees
     * that a page it was asked for is not among the ones it can write, and
     * produces nothing rather than a document quietly missing a page.
     */
    @Query(
        """
            SELECT ShareSession.*
                FROM ShareSession
                WHERE NOT EXISTS (
                    SELECT 1 FROM ShareItem
                        JOIN Page ON sharePageId = pageId
                    WHERE shareItemId = shareSessionId
                        AND Page.status != 'Invalid'
                        AND (Page.status != 'Output' OR (Page.recognitionStatus > 1 AND
                            (Page.recognitionStatus % 2 != 1 OR Page.recognitionJob != 'Recognize')))
                )
        """
    )
    @Transaction
    fun queryShareSessionItems(): Flow<List<ShareSessionItems>>

    @Query(
        """
            SELECT COALESCE(COUNT(shareItemId), 0) 
                FROM ShareItem GROUP BY shareItemId
        """
    )
    fun queryHasShareSessions(): Flow<Int?>

    @Query(
        """
            SELECT paperSizeId FROM Page WHERE pageId = :pageId
        """
    )
    fun queryPagePaperSize(pageId: Page.Id): Flow<Page.Paper?>

    @Query(
        """
            SELECT paperOrientation FROM Page WHERE pageId = :pageId
        """
    )
    fun queryPagePaperOrientation(pageId: Page.Id): Flow<Page.Paper.Orientation?>

    @Update(entity = Page::class)
    suspend fun updatePagePaper(paper: PagePaper)

    /**
     * Build a set of page status great than this.
     * Used to safe update status e.g. we are trying to set status [Page.Status.Complete]
     * when page has status [Page.Status.Original]
     */
    private fun Page.Status.expected(): Set<Page.Status> =
        Page.Status.entries.filter {
            it.ordinal > this.ordinal
        }.toSet()


    /**
     * Build a set of page status great OR equal than this.
     * Used to check page status
     */
    private fun Page.Status.required(): Set<Page.Status> =
        Page.Status.entries.filter {
            it.ordinal >= this.ordinal
        }.toSet()

    companion object : Tag by AppTagger("EasyScanDao")
}
