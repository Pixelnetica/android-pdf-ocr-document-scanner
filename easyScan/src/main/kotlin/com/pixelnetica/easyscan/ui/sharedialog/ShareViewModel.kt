package com.pixelnetica.easyscan.ui.sharedialog

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.data.EasyScanRepository
import com.pixelnetica.easyscan.data.ShareSession
import com.pixelnetica.easyscan.ui.viewitem.PageViewId
import com.pixelnetica.support.Tag
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import javax.inject.Inject
import javax.inject.Named
import com.pixelnetica.easyscan.analytics.AnalyticsEvent
import com.pixelnetica.easyscan.analytics.AppAnalytics

@HiltViewModel
class ShareViewModel
@Inject constructor(
    private val repository: EasyScanRepository,
    @Named("pages") pages: List<PageViewId>,
    ) : ViewModel() {

    private val pageIds = pages.map { it.id }

    val previews: Flow<List<Bitmap?>> =
        repository
            .queryPagePreviews(pageIds)
            .map { pageBitmaps ->
                // Keep order!
                val associations = pageBitmaps.associateBy { it.pageId }
                pageIds.map {
                    associations[it]?.bitmap
                }
            }

    val hasText = repository
        .queryPagesHaveText(pageIds)

    /**
     * At least one of these pages has lost its image, so there is nothing to
     * export it from. The dialog says so rather than quietly leaving the page
     * out of the document the user asked for.
     */
    val hasUnavailablePages = repository
        .queryPagesUnavailable(pageIds)

    /**
     * An export that could not be written, as the exception that stopped it.
     * The dialog reports it instead of bringing its buttons back as though
     * nothing had been asked for, and keeps reporting it until the next
     * export is asked for - a failure that stayed on screen over a later,
     * successful export would be a lie about it.
     */
    private val exportFailure = MutableStateFlow<String?>(null)
    val shareFailure = exportFailure.asStateFlow()

    init {
        repository.queryShareFailure()
            .onEach { exportFailure.value = it }
            .launchIn(viewModelScope)
    }

    /**
     * To show progress bar
     */
    val hasShareSessions = repository
        .queryHasShareSessions()

    val singlePage = pages.size < 2

    /**
     * How many pages this dialog is sharing, known before any preview has
     * loaded. The preview strip reserves this many cells up front instead of
     * sizing itself from [previews], and that is deliberate: within a single
     * layout pass a lazy list resolves how many items it has, and then the
     * items themselves, through two separate reads of the same derived state.
     * A count that grows between those two reads leaves the list measuring an
     * item the earlier read does not know about. Keeping the count out of the
     * observed state removes that possibility instead of narrowing the window,
     * so this stays a plain value and never becomes a flow.
     */
    val pageCount = pageIds.size

    enum class ShareType {
        PNG,
        TIFF,
        PDF,
        Text,
    }

    fun sharePages(type: ShareType) {
        // The dialog stays open across exports, so a message from the last one
        // must not outlive the request that replaces it.
        exportFailure.value = null
        val shareType = ShareSession.Type.values()[type.ordinal]
        AppAnalytics.log(
            AnalyticsEvent.ShareDocument(
                format = type.name.lowercase(),
                pageCount = pageIds.size,
            )
        )
        repository.createShareSession(shareType, pageIds)
    }
}

@Module
@InstallIn(ViewModelComponent::class)
object ShareViewModelModule {
    @Provides
    @ViewModelScoped
    @Named("pages")
    fun provideSharePageViewIdList(savedStateHandle: SavedStateHandle): List<PageViewId> {
        val key = "pages"
        return savedStateHandle.get<String>(key)
            .orEmpty()
            .split(",")
            .map {
                PageViewId(it.trim().toLong())
            }
    }
}

internal object Logger: Tag by AppTagger("ShareViewModel")