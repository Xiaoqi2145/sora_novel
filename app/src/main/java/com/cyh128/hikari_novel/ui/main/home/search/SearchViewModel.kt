package com.cyh128.hikari_novel.ui.main.home.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelCover
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.SearchField
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.SearchHistoryRepository
import com.cyh128.hikari_novel.data.source.local.database.search_history.SearchHistoryEntity
import com.cyh128.hikari_novel.data.source.NovelProviderRegistry
import com.cyh128.hikari_novel.data.source.SourceCatalog
import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val providers: NovelProviderRegistry,
    private val sourceCatalog: SourceCatalog,
    private val appRepository: AppRepository,
    private val searchHistoryRepository: SearchHistoryRepository
) : ViewModel() {
    private val requestState = SearchRequestState()
    private var searchJob: Job? = null

    val listViewType get() = appRepository.getListViewType()

    val pager: MutableList<NovelCover> = mutableListOf() //指针，勿动

    var historyList: MutableList<String> = mutableListOf() //指针，勿动

    val hasQuery get() = ::keyword.isInitialized
    lateinit var keyword: String //搜索词
    lateinit var searchMode: SearchField //搜索模式 标题或作者
    var searchSource: NovelSource = sourceCatalog.sources.first().source

    private val _initialResult = MutableLiveData<SearchInitialResult>()
    val initialResult: LiveData<SearchInitialResult> = _initialResult

    sealed class SearchInitialResult {
        data object Content : SearchInitialResult()
        data object Empty : SearchInitialResult()
        data class Error(val message: String?) : SearchInitialResult()
    }

    fun getData(isInit: Boolean) {
        if (!isInit && (searchJob?.isActive == true || !haveMore())) return
        val request = requestState.begin(
            source = searchSource,
            keyword = keyword,
            field = searchMode,
            reset = isInit
        )
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (isInit) {
                pager.clear()
            }
            val page = requestState.page() ?: return@launch
            providers.get(request.source).search(
                NovelSearchQuery(
                    keyword = request.keyword,
                    field = request.field,
                    page = page
                )
            ).onSuccess { success ->
                if (!requestState.isCurrent(request)) return@onSuccess
                requestState.commitPage(request, page, success.nextPage)
                if (success.items.isEmpty()) {
                    if (isInit) _initialResult.setValue(SearchInitialResult.Empty)
                    else sendEvent(Event.LoadSuccessEvent, "event_search_content_fragment")
                    sendEvent(Event.SearchResultEmptyEvent, "event_search_activity")
                } else {
                    pager.addAll(success.items)
                    if (isInit) {
                        _initialResult.setValue(SearchInitialResult.Content)
                        sendEvent(Event.SearchInitSuccessEvent,"event_search_activity")
                    }
                    else sendEvent(Event.LoadSuccessEvent,"event_search_content_fragment")
                }
            }.onFailure { failure ->
                if (!requestState.isCurrent(request)) return@onFailure
                requestState.failPage(request)
                when ((failure as? SourceException)?.kind) {
                    SourceErrorKind.RATE_LIMITED -> {
                        if (isInit) {
                            _initialResult.setValue(
                                SearchInitialResult.Error(failure.message)
                            )
                        }
                        if (isInit) {
                            sendEvent(Event.SearchInitErrorCauseByInFiveSecondEvent,"event_search_activity")
                        } else {
                            sendEvent(Event.SearchLoadErrorCauseByInFiveSecondEvent,"event_search_content_fragment")
                        }
                    }
                    else -> {
                        if (isInit) {
                            _initialResult.setValue(SearchInitialResult.Error(failure.toUserMessage()))
                        }
                        val message = failure.toUserMessage()
                        sendEvent(Event.NetworkErrorEvent(message),"event_search_activity")
                        sendEvent(Event.NetworkErrorEvent(message),"event_search_content_fragment")
                    }
                }
            }
        }
    }

    fun haveMore() = requestState.haveMore()

    fun getSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            searchHistoryRepository.getAll().also {
                if (it == null) return@launch
                else {
                    historyList.clear()
                    historyList.addAll(it)
                    historyList.reverse()
                    sendEvent(Event.RefreshSearchHistoryEvent,"event_search_activity")
                }
            }
        }
    }

    fun addOrReplaceSearchHistory(searchHistoryEntity: SearchHistoryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            searchHistoryRepository.addOrReplace(searchHistoryEntity)
            getSearchHistory()
        }
    }

    val searchPageUrl get() = providers.get(searchSource).searchPageUrl

    fun capabilities() = providers.get(searchSource).capabilities

    fun resolveImportedUrl(url: String): BookKey? = sourceCatalog.resolveUrl(url)

    fun sources() = sourceCatalog.sources

    fun deleteAllSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            searchHistoryRepository.deleteAll()
            historyList.clear()

            sendEvent(Event.RefreshSearchHistoryEvent,"event_search_activity")
        }
    }

}
