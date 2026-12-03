package com.pixelnetica.easyscan.ui.cropscreen

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.data.DataFile
import com.pixelnetica.easyscan.data.EasyScanRepository
import com.pixelnetica.easyscan.data.Page
import com.pixelnetica.easyscan.data.PageState
import com.pixelnetica.easyscan.ui.viewitem.PageViewId
import com.pixelnetica.easyscan.ui.viewitem.providePageViewId
import com.pixelnetica.scanning.ScanCutout
import com.pixelnetica.scanning.ScanOrientation
import com.pixelnetica.scanning.ScanPicture
import com.pixelnetica.support.Tag
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class CropScreenViewModel @Inject constructor(
    private val repository: EasyScanRepository,
    @Named("cropPageId") private val pageViewId: PageViewId
): ViewModel() {

    private val pageId = pageViewId.id

    private data class PageContent(
        val picture: ScanPicture?,
        val inputFile: DataFile.Id?,
        val orientation: ScanOrientation?,
        val imageCutout: ScanCutout?,
        val inputCutout: ScanCutout?,
        val originCutout: ScanCutout?,
        val originOrientation: ScanOrientation?,
    ) {
        constructor(
            picture: ScanPicture?,
            inputFile: DataFile.Id?,
            orientation: ScanOrientation?,
            imageCutout: ScanCutout?,
            inputCutout: ScanCutout?,
            ) : this(picture, inputFile, orientation, imageCutout, inputCutout, imageCutout, orientation)
        fun rotate(clockwise: Boolean): PageContent =
            copy(
                orientation =
                    if (clockwise) {
                        orientation?.rotateCW()
                    } else {
                        orientation?.rotateCCW()
                    }
            )

        fun revertCutout(expand: Boolean): PageContent =
            copy(
                imageCutout = inputCutout?.let {
                    // Make a copy of input cutout
                    ScanCutout(it).apply {
                        if (expand) {
                            // Expand is specified
                            expand()
                        }
                    }
                }
            )

        fun changeCutout(cutout: ScanCutout?): PageContent =
            copy(imageCutout = cutout)
    }

    private val pageInvalid = MutableStateFlow(false)

    private val pageContent = MutableStateFlow<PageContent?>(null).apply {
        // Query repository updates
        repository.queryPagePictureState(pageId, false, Page.Status.Input).map { state: PageState ->
            pageInvalid.value = state.page.status == Page.Status.Invalid
            PageContent(
                state.picture, state.input?.inputImageFileId, state.page.orientation,
                state.page.cutout, state.input?.inputCutout,
            )
        }.onEach { incoming: PageContent ->
            val draft = value
            if (!pageInvalid.value && draft?.picture != null && incoming.picture != null &&
                draft.inputFile == incoming.inputFile
            ) {
                incoming.picture.close()
                value = incoming.copy(
                    picture = draft.picture,
                    imageCutout = if (draft.imageCutout != draft.originCutout) draft.imageCutout else incoming.imageCutout,
                    orientation = if (draft.orientation != draft.originOrientation) draft.orientation else incoming.orientation,
                )
            } else {
                value = incoming
            }
        }.launchIn(viewModelScope)
    }

    val imagePicture = pageContent
        .filterNotNull()
        .map {
            it.picture
        }.distinctUntilChanged()
        .stateIn(viewModelScope, started = SharingStarted.Eagerly, initialValue = null)

    /**
     * The page has no image to crop, and none is coming.
     *
     * Asked of the page's own state rather than of whether a picture has
     * arrived: a picture is also absent while one is still being produced, and
     * telling someone their image is gone when it is merely not ready yet
     * would be a worse answer than the waiting it replaces. This is the same
     * state the list and the viewer report, asked here so this screen does not
     * depend on being reached only through a control disabled in time.
     */
    val imageUnavailable = pageInvalid.asStateFlow()

    val imageOrientation = pageContent
        .filterNotNull()
        .map {
            it.orientation
        }.distinctUntilChanged()
        .stateIn(viewModelScope, started = SharingStarted.Eagerly, initialValue = null)


    val imageCutout = pageContent
        .filterNotNull()
        .map {
            it.imageCutout
        }.distinctUntilChanged()
        .stateIn(viewModelScope, started = SharingStarted.Eagerly, initialValue = null)


    val canExpandCutout = imageCutout.map {
        it?.isDefined == true
    }.stateIn(viewModelScope, started = SharingStarted.Eagerly, initialValue = false)


    val canRevertCutout = pageContent
        .filterNotNull()
        .map {
            it.inputCutout?.isDefined == true
        }.distinctUntilChanged()
        .stateIn(viewModelScope, started = SharingStarted.Eagerly, initialValue = false)


    fun rotatePage(clockwise: Boolean) {
        pageContent.value = pageContent.value?.rotate(clockwise)
    }

    fun revertCutout(expand: Boolean) {
        pageContent.value = pageContent.value?.revertCutout(expand)
    }

    fun changeCutout(cutout: ScanCutout?) {
        pageContent.value = pageContent.value?.changeCutout(cutout)
    }

    internal var onCropStarted: ((Page.Id) -> ((Result<Int>) -> Unit))? = null
    private var departed = false

    fun acceptChanges() {
        if (departed) return
        departed = true
        if (pageInvalid.value) return
        val draft = pageContent.value ?: return
        val cutout = draft.imageCutout ?: return
        val orientation = draft.orientation ?: return
        val rotated = orientation != draft.originOrientation
        if (cutout != draft.originCutout) {
            val snapshot = cutout.writeBytes(false)
            val onSaved = onCropStarted?.invoke(pageId) ?: {}
            repository.setPageCutout(pageId, snapshot, orientation, rotated, onSaved)
        } else if (rotated) {
            repository.setPageOrientation(pageId, orientation)
        }
    }

    override fun onCleared() {
        acceptChanges()
        onCropStarted = null
        super.onCleared()
    }

    companion object : Tag by AppTagger("CutoutScreenViewModel")
}

@Module
@InstallIn(ViewModelComponent::class)
object CropPageViewModelModule {
    @Provides
    @ViewModelScoped
    @Named("cropPageId")
    fun provideCropPageViewId(savedStateHandle: SavedStateHandle) =
        savedStateHandle.providePageViewId("cropPageId")
}

