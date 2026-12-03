package com.pixelnetica.easyscan.ui.textscreen

import android.graphics.RectF
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelnetica.design.lang.LanguageManager
import com.pixelnetica.easyscan.AppTagger
import com.pixelnetica.easyscan.data.EasyScanRepository
import com.pixelnetica.easyscan.data.Page
import com.pixelnetica.easyscan.data.TextProfile
import com.pixelnetica.easyscan.ui.viewitem.PageViewId
import com.pixelnetica.easyscan.ui.viewitem.providePageViewId
import com.pixelnetica.scanning.ScanText
import com.pixelnetica.support.Tag
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class TextScreenViewModel @Inject constructor(
    private val repository: EasyScanRepository,
    private val languageManager: LanguageManager,
    @Named("textPageId") pageViewId: PageViewId,
): ViewModel() {

    private val pageId = pageViewId.id

    // To show current languages
    val languagesTitle = languageManager.getDisplayString(2)

    // ReadHandler implementation
    val editorPicture = repository.queryOriginalPicture(pageId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val textProfile = repository.queryTextProfile(pageId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val recognitionFailures = repository.queryRecognitionFailures(pageId)
    private val _editConflicts = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val editConflicts = _editConflicts.asSharedFlow()
    private val _refreshDecision = MutableStateFlow(false)
    val refreshDecision = _refreshDecision.asStateFlow()

    enum class RefreshChoice { Save, Discard, KeepEditing }
    private class Draft(val text: ScanText, val resultId: String?)
    private var draft: Draft? = null
    private var persistedText = initialModifiedText

    /**
     * The page has no image to read from, and none is coming.
     *
     * Asked of the page's own state rather than of whether a picture has
     * arrived: a picture is also absent while one is still being produced, and
     * telling someone their image is gone when it is merely not ready yet
     * would be a worse answer than the waiting it replaces.
     */
    val imageUnavailable: Flow<Boolean> =
        repository
            .queryPagePictureState(pageId, preview = false, requiredStatus = null)
            .map { it.page.status == Page.Status.Invalid }
            .distinctUntilChanged()

    val lookupRect: Flow<RectF?> =
        repository
            .queryRecognitionLookup(pageId)

    val lookupProgress: Flow<Int> =
        repository
            .queryRecognitionProgress(pageId)

    val originalText: Flow<ScanText> =
        repository
            .queryOriginalText(pageId)
            .shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    private val _modifiedText = MutableStateFlow(initialModifiedText).apply {
        repository
            .queryModifiedText(pageId)
            .distinctUntilChanged()
            .onEach { modifiedText ->
                persistedText = modifiedText
                if (draft == null) emit(modifiedText)
            }.launchIn(viewModelScope)
    }
    val modifiedText: Flow<ScanText> = _modifiedText

    val hasText: Flow<Boolean> =
        originalText.map {
            it.isReady
        }

    fun cancel(generation: Long) = repository.cancelRecognition(pageId, generation)

    fun requestRefresh() {
        if (textProfile.value?.canRefresh != true) return
        if (draft != null) _refreshDecision.value = true
        else repository.refreshRecognition(pageId)
    }

    fun chooseRefresh(choice: RefreshChoice) {
        if (!_refreshDecision.value) return
        _refreshDecision.value = false
        when (choice) {
            RefreshChoice.Save -> saveChanges()
            RefreshChoice.Discard -> {
                draft = null
                _modifiedText.value = persistedText
                requestRefresh()
            }
            RefreshChoice.KeepEditing -> Unit
        }
    }

    fun keepExisting(profile: TextProfile) {
        viewModelScope.launch { repository.acknowledgeTextProfile(pageId, profile) }
    }

    fun onModifiedTextChanged(modifiedText: ScanText) {
        val profile = textProfile.value ?: return
        if (modifiedText == _modifiedText.value) return
        val previous = draft
        draft = Draft(modifiedText, if (previous == null) profile.resultId else previous.resultId)
        _modifiedText.value = modifiedText
    }

    fun delete() {
        draft = null
        _refreshDecision.value = false
        repository.deleteRecognition(pageId)
    }

    fun saveChanges() {
        val saved = draft ?: return
        viewModelScope.launch(NonCancellable) {
            val accepted = repository.saveTextDraft(pageId, saved.resultId, saved.text)
            if (accepted && draft === saved) draft = null
            if (!accepted) _editConflicts.tryEmit(Unit)
        }
    }

    init {
        textProfile.onEach { profile ->
            val current = draft
            if (current != null && (profile?.hasSavedText != true || current.resultId != profile.resultId)) {
                _editConflicts.tryEmit(Unit)
            }
        }.launchIn(viewModelScope)
        repository.refreshRecognition(pageId, initialOnly = true)
    }

    data class InconsistentLanguages(val currentLanguages: String, val textLanguages: String)

    // Skip empty original text when compare languages
    private val consistentText = originalText.filter { it.isReady }

    val inconsistentLanguages get() =
        combine(languageManager.languageStore, consistentText) { langStore, text ->
            if (text.checkLanguages(langStore.languages)) {
                null
            } else {
                InconsistentLanguages(langStore.languages, text.languages)
            }
        }.shareIn(viewModelScope, SharingStarted.Eagerly, 1)

    companion object: Tag by AppTagger("TextScreenViewModel") {
        private val initialModifiedText = ScanText()
    }
}

@Module
@InstallIn(ViewModelComponent::class)
object TextPageViewModelModule {
    @Provides
    @ViewModelScoped
    @Named("textPageId")
    fun provideTextPageViewId(savedStateHandle: SavedStateHandle) =
        savedStateHandle.providePageViewId("textPageId")
}
