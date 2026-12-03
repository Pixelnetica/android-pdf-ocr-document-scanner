package com.pixelnetica.easyscan.ui.pagescreen

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.data.EasyScanRepository
import com.pixelnetica.easyscan.data.Page
import com.pixelnetica.easyscan.ui.viewitem.PageViewId
import com.pixelnetica.easyscan.ui.viewitem.PageViewProfile
import com.pixelnetica.easyscan.ui.viewitem.providePageViewId
import com.pixelnetica.scanning.RefineFeature
import com.pixelnetica.support.Tag
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class PageSliderViewModel @Inject constructor(
    private val repository: EasyScanRepository,
    @Named("startPageId")
    startPageId: PageViewId,
    ) : ViewModel() {

    private val pageContentCache = mutableMapOf<Page.Id, PageContent>()
    private var selectedPage: PageContent? = null

    val pageContent = repository.pageIds.map { ids ->
        pageContentCache.keys.retainAll(ids.toSet())
        ids.map { pageId -> contentFor(pageId) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun contentFor(pageId: Page.Id) = pageContentCache.getOrPut(pageId) { PageContent(pageId) }

    internal fun selectPage(content: PageContent) {
        if (selectedPage === content) return
        selectedPage?.let { previous ->
            if (!previous.attached) previous.clearPreview()
        }
        selectedPage = content
    }

    internal fun beginCrop(pageId: Page.Id): (Result<Int>) -> Unit = contentFor(pageId).preview.beginCrop()

    // Page to scroll after operations
    private val _showPageId = MutableStateFlow(startPageId)
    val showPageId = _showPageId.asStateFlow()

    internal fun consumeShowPage(pageId: PageViewId) {
        _showPageId.compareAndSet(pageId, PageViewId.Undefined)
    }

    inner class PageContent(private val pageId: Page.Id) {

        fun asKey(): Long = pageId.id

        fun asArg(): String = pageId.id.toString()

        fun asViewId(): PageViewId = PageViewId(pageId)

        internal var attached = false
            private set

        internal var viewport: PreviewViewport? = null

        internal fun clearPreview() {
            preview.clearFrame()
            viewport = null
        }

        internal val preview = CropPreviewState(
            viewModelScope,
            repository.queryViewerPage(pageId),
            { page -> repository.isViewerFileAvailable(pageId, page) },
            repository::renderViewerBitmap,
        )

        internal suspend fun observePreview() {
            attached = true
            try {
                preview.observe()
            } finally {
                attached = false
                if (selectedPage !== this) clearPreview()
            }
        }

        val profile  =
            repository
                .queryPageProfile(pageId)
                .filterNotNull()
                .map { pageProfile ->
                    PageViewProfile(pageProfile)
                }

        fun deletePage() {
            repository.deletePages(pageId)
        }

        fun rotatePage() {
            repository.rotatePage(pageId, false)
        }

        fun setShadows(shadows: Boolean) {
            repository.setPageShadows(pageId, shadows)
        }

        fun setProfile(profile: PageViewProfile.Type) {
            repository.setPageProfile(
                pageId,
                when (profile) {
                    PageViewProfile.Type.Original -> RefineFeature.Profile.Type.Original
                    PageViewProfile.Type.Bitonal -> RefineFeature.Profile.Type.Bitonal
                    PageViewProfile.Type.Monochrome -> RefineFeature.Profile.Type.Monochrome
                    PageViewProfile.Type.Colored -> RefineFeature.Profile.Type.Colored
                }
            )
        }

        override fun toString(): String =
            "PageSliderViewModel {pageId=${pageId.id}}"
    }

    fun insertNewPages(insertAfter: PageContent?, uriList: List<Uri>) {
        repository.insertPages(
            uriList,
            insertAfter?.asViewId()?.id ?: Page.Id.Undefined,
        ) { pageIds ->
            _showPageId.value =
                pageIds.firstOrNull()
                    ?.let { PageViewId(it) }
                    ?: PageViewId.Undefined
        }
    }

    companion object: Tag by AppTagger("PageSliderViewModel") {
        const val REPRESENTATIVE = "PageSlider"
    }
}

@Module
@InstallIn(ViewModelComponent::class)
object PageSliderViewModelModule {
    @Provides
    @ViewModelScoped
    @Named("startPageId")
    fun provideStartPageId(savedStateHandle: SavedStateHandle): PageViewId {
        return savedStateHandle.providePageViewId("startPageId")
    }
}