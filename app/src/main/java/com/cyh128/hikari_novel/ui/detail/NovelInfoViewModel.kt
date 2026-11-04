package com.cyh128.hikari_novel.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.Novel
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.model.ReaderOrientation
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.BookshelfRepository
import com.cyh128.hikari_novel.data.repository.HorizontalReadRepository
import com.cyh128.hikari_novel.data.repository.VerticalReadRepository
import com.cyh128.hikari_novel.data.repository.VisitHistoryRepository
import com.cyh128.hikari_novel.data.repository.ReaderRepository
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.repository.epub.EpubExporter
import com.cyh128.hikari_novel.data.source.NovelProviderRegistry
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.RemoteBookshelfProvider
import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.BookshelfEntity
import com.cyh128.hikari_novel.data.source.local.database.visit_history.VisitHistoryEntity
import com.cyh128.hikari_novel.util.TimeUtil
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import javax.inject.Inject
import java.io.File

@HiltViewModel
class NovelInfoViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val visitHistoryRepository: VisitHistoryRepository,
    private val verticalReadRepository: VerticalReadRepository,
    private val horizontalReadRepository: HorizontalReadRepository,
    private val bookshelfRepository: BookshelfRepository,
    private val readerRepository: ReaderRepository,
    private val providers: NovelProviderRegistry,
    private val features: ProviderFeatureRegistry,
    private val epubExporter: EpubExporter
) : ViewModel() {
    var novelInfo: NovelInfo? = null
    lateinit var novel: Novel private set
    private var catalog: Novel? = null
    var aid: String = ""
    private var bid: String? = null
    private var book = BookKey(NovelSource.WENKU8, "0")
    private var sourceUrl: String = ""
    private var catalogRequestStarted = false

    private var isInBookshelf: Boolean = false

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

    val novelUrl get() = sourceUrl.ifBlank {
        providers.get(book).detailUrl(book)
    }

    fun capabilities() = features.capabilities(book.source)

    fun supportsComments() = capabilities().comments
    fun supportsRemoteBookshelf() = capabilities().remoteBookshelf
    fun supportsVote() = capabilities().vote
    fun supportsChapterDownload() = capabilities().chapterDownload

    fun configureSource(storageId: String) {
        if (aid == storageId && novelInfo != null) return
        book = BookKey.fromStorageId(storageId)
        aid = storageId
        novelInfo = null
        catalog = null
        sourceUrl = ""
        catalogRequestStarted = false
    }

    fun hasCatalog(): Boolean = catalog != null

    fun catalogOrNull(): Novel? = catalog

    fun deleteReadHistory(cid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (readOrientation == ReaderOrientation.Vertical) verticalReadRepository.delete(aid, cid)
            else horizontalReadRepository.delete(aid, cid)
        }
    }

    fun isInBookshelf() {
        viewModelScope.launch(Dispatchers.IO) {
            val result = bookshelfRepository.getByAid(aid)
            if (result == null) {
                isInBookshelf = false
                bid = null
                sendEvent(Event.NotInBookshelfEvent,"event_novel_info_content_fragment")
            } else {
                isInBookshelf = true
                bid = result.bid
                sendEvent(Event.InBookshelfEvent,"event_novel_info_content_fragment")
            }
        }
    }

    fun isLoggedIn(): Boolean = features.features(book).account?.isLoggedIn() == true

    fun loadNovelAndChapter() {
        viewModelScope.launch(Dispatchers.IO) {
            val infoRequest = async {
                providers.get(book).getDetail(book)
            }
            infoRequest.await()
                .onSuccess { success ->
                    novelInfo = success
                    sourceUrl = success.sourceUrl
                    sendEvent(
                        Event.NovelInfoLoadedEvent(success),
                        "event_novel_info_activity"
                    )
                    getChapter()
                }
                .onFailure { failure ->
                    sendEvent(
                        Event.NetworkErrorEvent(failure.toUserMessage()),
                        "event_novel_info_activity"
                    )
                }
        }
    }

    fun loadCatalogIfNeeded() {
        if (hasCatalog() || catalogRequestStarted) return
        catalogRequestStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            getChapter()
        }
    }

    private suspend fun getChapter() {
        catalogRequestStarted = true
        val result = providers.get(book).getCatalog(book)
        result
            .onSuccess { success ->
                applyCatalog(success)
            }.onFailure { failure ->
                catalogRequestStarted = false
                sendCatalogFailure(failure.toUserMessage())
            }
    }

    private fun sendCatalogFailure(message: String?) {
        sendEvent(
            Event.NovelCatalogFailedEvent(message),
            "event_novel_info_activity"
        )
        sendEvent(
            Event.NovelCatalogFailedEvent(message),
            "event_novel_info_content_fragment"
        )
    }

    private fun applyCatalog(volumes: List<Volume>) {
        catalogRequestStarted = true
        val built = Novel(
            book = book,
            volume = volumes,
            title = novelInfo?.title.orEmpty()
        )
        novel = built
        catalog = built
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { addVisitHistory() }
            isInBookshelf()
        }
        sendEvent(
            Event.NovelCatalogLoadedEvent(built),
            "event_novel_info_activity"
        )
        sendEvent(
            Event.NovelCatalogLoadedEvent(built),
            "event_novel_info_content_fragment"
        )
    }

    private suspend fun addVisitHistory() { //添加浏览记录
        visitHistoryRepository.add(
            VisitHistoryEntity(
                aid = this.aid,
                title = novelInfo!!.title,
                img = novelInfo!!.imgUrl,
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
            readerRepository.enqueueDownloads(
                refs,
                info.title,
                info.imgUrl,
                novel.volume.sumOf { it.chapters.size }
            )
        }
    }

    fun exportEpub(
        onProgress: (completed: Int, total: Int) -> Unit,
        onResult: (Result<File>) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val info = novelInfo
            if (info == null || !::novel.isInitialized) {
                onResult(Result.failure(IllegalStateException("小说尚未加载完成")))
                return@launch
            }
            val result = epubExporter.export(novel, info, onProgress)
            launch(Dispatchers.Main) { onResult(result) }
        }
    }

    fun addOrRemoveBook() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!supportsRemoteBookshelf()) return@launch
            if (!isLoggedIn()) {
                sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                return@launch
            }
            val remoteBookshelf = features.features(book).remoteBookshelf ?: return@launch
            if (isInBookshelf) { //在书架中时
                remoteBookshelf.remove(book)
                    .onSuccess {
                        bookshelfRepository.delete(aid)
                        isInBookshelf = false
                        bid = null
                    }
                    .onFailure {
                        if ((it as? SourceException)?.kind == SourceErrorKind.LOGIN_REQUIRED) {
                            sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                        } else {
                            sendEvent(
                                Event.NetworkErrorEvent(it.toUserMessage()),
                                "event_novel_info_activity"
                            )
                        }
                    }
            } else {
                remoteBookshelf.add(book)
                    .onSuccess {
                        refreshLocalBookshelfEntry(remoteBookshelf)
                    }
                    .onFailure {
                        if ((it as? SourceException)?.kind == SourceErrorKind.LOGIN_REQUIRED) {
                            sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                        } else {
                            sendEvent(
                                Event.NetworkErrorEvent(it.toUserMessage()),
                                "event_novel_info_activity"
                            )
                        }
                    }
            }
            isInBookshelf() //重新获取bid
        }
    }

    private suspend fun refreshLocalBookshelfEntry(
        remoteBookshelf: RemoteBookshelfProvider
    ) {
        remoteBookshelf.entries().onSuccess { entries ->
            entries.firstOrNull { it.book == book }?.let { entry ->
                bookshelfRepository.upsert(
                    BookshelfEntity(
                        aid = entry.book.storageId,
                        bid = entry.sourceEntryId,
                        detailUrl = entry.detailUrl,
                        title = entry.title,
                        img = entry.coverUrl,
                        classId = entry.groupId ?: 0
                    )
                )
            }
        }.onFailure {
            sendEvent(
                Event.NetworkErrorEvent(it.toUserMessage()),
                "event_novel_info_activity"
            )
        }
    }
}
