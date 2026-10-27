package com.cyh128.hikari_novel.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.Novel
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.model.ReaderOrientation
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.BookshelfRepository
import com.cyh128.hikari_novel.data.repository.HorizontalReadRepository
import com.cyh128.hikari_novel.data.repository.VerticalReadRepository
import com.cyh128.hikari_novel.data.repository.VisitHistoryRepository
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.repository.ReaderRepository
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.repository.BiliNovelRepository
import com.cyh128.hikari_novel.data.repository.epub.EpubExporter
import com.cyh128.hikari_novel.data.source.remote.BiliNovelParser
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
    private val wenku8Repository: Wenku8Repository,
    private val appRepository: AppRepository,
    private val visitHistoryRepository: VisitHistoryRepository,
    private val verticalReadRepository: VerticalReadRepository,
    private val horizontalReadRepository: HorizontalReadRepository,
    private val bookshelfRepository: BookshelfRepository,
    private val readerRepository: ReaderRepository,
    private val biliNovelRepository: BiliNovelRepository,
    private val epubExporter: EpubExporter
) : ViewModel() {
    var novelInfo: NovelInfo? = null
    lateinit var novel: Novel private set
    private var catalog: Novel? = null
    var aid: String = ""
    private var bid: String? = null
    private var source: NovelSource = NovelSource.WENKU8
    private var remoteId: String = ""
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
        if (source == NovelSource.BILINOVEL) {
            "https://www.bilinovel.net/novel/$remoteId.html"
        } else {
            "https://${wenku8Repository.getWenku8Node()}/modules/article/articleinfo.php?id=$aid"
        }
    }
    private val chapterUrl get() =
        "https://${wenku8Repository.getWenku8Node()}/modules/article/reader.php?aid=$aid"

    fun configureSource(storageId: String) {
        if (aid == storageId && novelInfo != null) return
        source = NovelSource.fromStorageId(storageId)
        remoteId = NovelSource.remoteId(storageId)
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

    fun isLoggedIn(): Boolean = wenku8Repository.hasStoredLogin()

    fun loadNovelAndChapter() {
        viewModelScope.launch(Dispatchers.IO) {
            val infoRequest = async {
                when (source) {
                    NovelSource.BILINOVEL ->
                        biliNovelRepository.getNovelInfo("https://www.bilinovel.net/novel/$remoteId.html")
                    NovelSource.WENKU8 -> wenku8Repository.getNovelInfo(novelUrl)
                }
            }
            infoRequest.await()
                .onSuccess { success ->
                    novelInfo = success
                    sourceUrl = success.sourceUrl
                    if (source == NovelSource.BILINOVEL) {
                        sendEvent(Event.InBookshelfEvent, "event_novel_info_content_fragment")
                    }
                    sendEvent(
                        Event.NovelInfoLoadedEvent(success),
                        "event_novel_info_activity"
                    )
                    getChapter()
                }
                .onFailure { failure ->
                    sendEvent(Event.NetworkErrorEvent(failure.message), "event_novel_info_activity")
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
        if (source == NovelSource.BILINOVEL) {
            biliNovelRepository.cachedCatalog(remoteId)?.let { applyCatalog(it) }
        }
        val result = if (source == NovelSource.BILINOVEL) {
            biliNovelRepository.getCatalog(remoteId)
        } else {
            wenku8Repository.getChapter(chapterUrl)
        }
        result
            .onSuccess { success ->
                applyCatalog(success)
            }.onFailure { failure ->
                catalogRequestStarted = false
                sendCatalogFailure(failure.message)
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
            aid,
            if (source == NovelSource.BILINOVEL) BiliNovelParser.toReaderVolumes(volumes, aid) else volumes,
            novelInfo?.title.orEmpty(),
            source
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

    private suspend fun removeNovel() {
        wenku8Repository.removeNovel(bid!!)
            .onSuccess {
                bookshelfRepository.delete(aid)
            }.onFailure { failure ->
                sendEvent(Event.NetworkErrorEvent(failure.message),"event_novel_info_activity")
            }
    }

    private suspend fun addNovel() {
        wenku8Repository.addNovel(aid)
            .onSuccess { success ->
                if (!success) sendEvent(Event.AddToBookshelfFailure,"event_novel_info_content_fragment")
                else {
                    wenku8Repository.getBookshelf(0)
                        .onSuccess { bookshelf ->
                            val bnl = bookshelf.list.find { it.aid == aid }
                            bookshelfRepository.upsert(
                                BookshelfEntity(
                                    aid = bnl!!.aid,
                                    bid = bnl.bid,
                                    detailUrl = bnl.detailUrl,
                                    title = bnl.title,
                                    img = bnl.img,
                                    classId = 0
                                )
                            )
                        }.onFailure { failure ->
                            sendEvent(Event.NetworkErrorEvent(failure.message),"event_novel_info_activity")
                        }
                }
            }.onFailure { failure ->
                sendEvent(Event.NetworkErrorEvent(failure.message),"event_novel_info_activity")
            }
    }

    fun voteNovel() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!wenku8Repository.hasStoredLogin()) {
                sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                return@launch
            }
            wenku8Repository.novelVote(aid)
                .onSuccess { success ->
                    sendEvent(Event.VoteSuccessEvent(success),"event_novel_info_content_fragment")
                }.onFailure { failure ->
                    sendEvent(Event.NetworkErrorEvent(failure.message),"event_novel_info_activity")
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
            if (!wenku8Repository.hasStoredLogin()) {
                sendEvent(Event.LoginRequiredEvent, "event_novel_info_content_fragment")
                return@launch
            }
            if (source == NovelSource.BILINOVEL) {
                return@launch
            }
            if (isInBookshelf) { //在书架中时
                removeNovel()
            } else {
                addNovel()
            }
//            getAllBookshelf() //刷新书架列表

            /*
            获取最新的bookshelfList，不能用bookshelfRepository.bookshelfList.value
            否则获取不到最新的bookshelfList
            */
            isInBookshelf() //重新获取bid
        }
    }
}
