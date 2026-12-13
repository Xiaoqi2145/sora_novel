package com.cyh128.hikari_novel.ui.detail

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.Novel
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.ReaderOrientation
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.HorizontalReadRepository
import com.cyh128.hikari_novel.data.repository.LocalLibraryRepository
import com.cyh128.hikari_novel.data.repository.VerticalReadRepository
import com.cyh128.hikari_novel.data.repository.VisitHistoryRepository
import com.cyh128.hikari_novel.data.repository.ReaderRepository
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.repository.epub.EpubExporter
import com.cyh128.hikari_novel.data.source.NovelProviderRegistry
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.cyh128.hikari_novel.data.source.local.database.visit_history.VisitHistoryEntity
import com.cyh128.hikari_novel.util.TimeUtil
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import java.io.File

@HiltViewModel
class NovelInfoViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val visitHistoryRepository: VisitHistoryRepository,
    private val verticalReadRepository: VerticalReadRepository,
    private val horizontalReadRepository: HorizontalReadRepository,
    private val localLibraryRepository: LocalLibraryRepository,
    private val readerRepository: ReaderRepository,
    private val providers: NovelProviderRegistry,
    private val features: ProviderFeatureRegistry,
    private val epubExporter: EpubExporter
) : ViewModel() {
    // null means loading. Keep both results scoped to this Activity, including rotation
    // and fast catalog responses that arrive before the Fragment starts observing.
    private val detail = MutableLiveData<Result<NovelInfo>?>()
    val detailResult: LiveData<Result<NovelInfo>?> = detail
    private val catalog = MutableLiveData<Result<Novel>?>()
    val catalogResult: LiveData<Result<Novel>?> = catalog
    private val novelInfo get() = detail.value?.getOrNull()
    val novel get() = catalog.value?.getOrNull()
    private lateinit var book: BookKey
    val aid get() = book.storageId
    private var isLocalFavorite = false

    val readOrientation = appRepository.getReaderOrientation()

    fun getReadHistoryByCidFlow(cid: String) = if (readOrientation == ReaderOrientation.Vertical) {
        verticalReadRepository.getByCid(aid, cid)
    } else {
        horizontalReadRepository.getByCid(aid, cid)
    }

    fun getReadHistoryByVolumeFlow(volume: Int) = if (readOrientation == ReaderOrientation.Vertical) {
        verticalReadRepository.getByVolume(aid, volume)
    } else {
        horizontalReadRepository.getByVolume(aid, volume)
    }

    fun getLatestReadHistoryFlow() = if (readOrientation == ReaderOrientation.Vertical) {
        verticalReadRepository.getLatestChapter(aid)
    } else {
        horizontalReadRepository.getLatestChapter(aid)
    }

    fun deleteAllReadHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            if (readOrientation == ReaderOrientation.Vertical) {
                verticalReadRepository.deleteAll(aid)
            } else {
                horizontalReadRepository.deleteAll(aid)
            }
        }
    }

    val novelUrl get() = novelInfo?.details?.sourceUrl.orEmpty().ifBlank {
        providers.get(book).detailUrl(book)
    }

    fun capabilities() = features.capabilities(book.source)

    fun supportsComments() = capabilities().comments
    fun supportsRemoteBookshelf() = capabilities().remoteBookshelf
    fun supportsVote() = capabilities().vote
    fun supportsChapterDownload() = capabilities().chapterDownload

    fun observeLocalFavorite(): Flow<Boolean> =
        localLibraryRepository.observe(book).map { entry ->
            isLocalFavorite = entry != null
            isLocalFavorite
        }

    fun configureSource(storageId: String) {
        if (::book.isInitialized) return
        book = BookKey.fromStorageId(storageId)
        loadDetail()
    }

    fun deleteReadHistory(cid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (readOrientation == ReaderOrientation.Vertical) verticalReadRepository.delete(aid, cid)
            else horizontalReadRepository.delete(aid, cid)
        }
    }

    fun isLoggedIn(): Boolean = features.features(book).account?.isLoggedIn() == true

    fun retryDetail() {
        if (detail.value?.isFailure == true) loadDetail()
    }

    fun retryCatalog() {
        if (catalog.value?.isFailure == true) loadCatalog()
    }

    private fun loadDetail() {
        detail.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { providers.get(book).getDetail(book) }
            detail.value = result
            if (result.isSuccess) loadCatalog()
        }
    }

    private fun loadCatalog() {
        val info = novelInfo ?: return
        catalog.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { providers.get(book).getCatalog(book) }
            catalog.value = result.map { Novel(book, it, info.details.title) }
            if (result.isSuccess) {
                withContext(Dispatchers.IO) { runCatching { addVisitHistory() } }
            }
        }
    }

    private suspend fun addVisitHistory() { //添加浏览记录
        val info = novelInfo ?: return
        visitHistoryRepository.add(
            VisitHistoryEntity(
                aid = this.aid,
                title = info.details.title,
                img = info.details.coverUrl,
                time = TimeUtil.getTimeToken()
            )
        )
    }

    fun voteNovel() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!isLoggedIn()) {
                sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                return@launch
            }
            val voting = features.features(book).voting ?: return@launch
            voting.vote(book)
                .onSuccess { success ->
                    sendEvent(Event.VoteSuccessEvent(success),"event_novel_info_content_fragment")
                }.onFailure { failure ->
                    if ((failure as? SourceException)?.kind == SourceErrorKind.LOGIN_REQUIRED) {
                        sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                    } else {
                        sendEvent(
                            Event.NetworkErrorEvent(failure.toUserMessage()),
                            "event_novel_info_activity"
                        )
                    }
                }
        }
    }

    fun enqueueDownloads(refs: List<ChapterRef>) {
        viewModelScope.launch(Dispatchers.IO) {
            val info = novelInfo ?: return@launch
            val novel = novel ?: return@launch
            readerRepository.enqueueDownloads(
                refs,
                info.details.title,
                info.details.coverUrl,
                novel.volume.sumOf { it.chapters.size }
            )
        }
    }

    fun exportEpub(
        onProgress: (completed: Int, total: Int) -> Unit,
        onResult: (Result<File>) -> Unit
    ) {
        viewModelScope.launch {
            val info = novelInfo
            val novel = novel
            if (info == null || novel == null) {
                onResult(Result.failure(IllegalStateException("小说尚未加载完成")))
                return@launch
            }
            val result = withContext(Dispatchers.IO) { epubExporter.export(novel, info, onProgress) }
            onResult(result)
        }
    }

    fun addOrRemoveBook() {
        viewModelScope.launch(Dispatchers.IO) {
            val info = novelInfo
            if (info == null) return@launch
            if (isLocalFavorite) {
                localLibraryRepository.remove(book)
            } else {
                localLibraryRepository.add(
                    book = book,
                    info = info,
                    detailUrl = novelUrl
                )
            }
            sendEvent(Event.LocalFavoriteChangedEvent, "event_novel_info_content_fragment")
        }
    }
}
