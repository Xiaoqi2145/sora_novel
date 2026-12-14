package com.cyh128.hikari_novel.ui.main.bookshelf

import androidx.lifecycle.ViewModel
import com.cyh128.hikari_novel.data.model.BookKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.data.model.BookshelfNovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.BookshelfRepository
import com.cyh128.hikari_novel.data.repository.BookshelfSyncException
import com.cyh128.hikari_novel.data.repository.BookshelfSyncer
import com.cyh128.hikari_novel.data.repository.LocalLibraryRepository
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.util.ResourceUtil
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BookshelfViewModel @Inject constructor(
    private val wenku8Repository: Wenku8Repository,
    private val appRepository: AppRepository,
    private val bookshelfRepository: BookshelfRepository,
    private val bookshelfSyncer: BookshelfSyncer,
    private val localLibraryRepository: LocalLibraryRepository,
    private val features: ProviderFeatureRegistry
) : ViewModel() {
    var getAllFlow = bookshelfRepository.getAll()

    fun getByClassIdFlow(classId: Int) = bookshelfRepository.getByClassId(classId)

    val librarySource = MutableStateFlow<NovelSource?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getLocalLibraryFlow() = librarySource.flatMapLatest(localLibraryRepository::observeAll)

    fun removeLocal(book: BookKey) {
        viewModelScope.launch { localLibraryRepository.remove(book) }
    }

    val maxCollection get() = bookshelfRepository.getMaxCollection()

    val listViewType get() = appRepository.getListViewType()

    fun isLoggedIn() = features.features(NovelSource.WENKU8).account?.isLoggedIn() == true

    private fun supportsRemoteBookshelf() =
        features.features(NovelSource.WENKU8).remoteBookshelf != null

    //批量移除小说
    fun removeNovelFromList(list: List<BookshelfNovelInfo>, classId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!isLoggedIn()) {
                sendEvent(Event.LoginRequiredEvent, "event_bookshelf_fragment")
                return@launch
            }
            if (!supportsRemoteBookshelf()) return@launch
            wenku8Repository.removeNovelFromList(list.map { it.bid }, classId)
                .onSuccess {
                    list.forEach { bookshelfRepository.delete(it.aid) }
                }.onFailure { failure ->
                    sendEvent(Event.NetworkErrorEvent(failure.message), "event_bookshelf_fragment")
                }
        }
    }

    //移动到其它书架
    fun moveNovelToOther(list: List<BookshelfNovelInfo>, classId: Int, newClassId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!isLoggedIn()) {
                sendEvent(Event.LoginRequiredEvent, "event_bookshelf_fragment")
                return@launch
            }
            if (!supportsRemoteBookshelf()) return@launch
            wenku8Repository.moveNovelToOther(list.map { it.bid }, classId, newClassId)
                .onSuccess {
                    list.forEach { b -> bookshelfRepository.updateClassId(b.aid, newClassId) }
                }.onFailure { failure ->
                    sendEvent(Event.NetworkErrorEvent(failure.message), "event_bookshelf_fragment")
                }
        }
    }

    fun getAllBookshelf() {
        if (!isLoggedIn()) {
            sendEvent(Event.LoginRequiredEvent, "event_bookshelf_fragment")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            bookshelfSyncer.sync()
                .onSuccess { sendEvent(Event.LoadSuccessEvent, "event_bookshelf_fragment") }
                .onFailure { failure ->
                    val msg = if (failure is BookshelfSyncException) {
                        val classIds = failure.failedClassIds
                            .joinToString("、") { (it + 1).toString() }
                        ResourceUtil.getString(
                            R.string.bookshelf_sync_partial_failure_prefix
                        ) + classIds +
                            ResourceUtil.getString(R.string.bookshelf_sync_partial_failure_suffix)
                    } else {
                        failure.message
                    }
                    sendEvent(Event.NetworkErrorEvent(msg), "event_bookshelf_fragment")
                }
        }
    }
}
