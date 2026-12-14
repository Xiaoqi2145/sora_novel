package com.cyh128.hikari_novel.ui.main.home.completion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.LoadMode
import com.cyh128.hikari_novel.data.model.NovelCover
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CompletionViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val features: ProviderFeatureRegistry,
    savedState: androidx.lifecycle.SavedStateHandle
) : ViewModel() {
    private val source = NovelSource.valueOf(checkNotNull(savedState.get<String>("source")))
    private var currentIndex: Int = 0
    private var maxNum: Int? = null //总页数

    val listViewType get() = appRepository.getListViewType()

    val pager: MutableList<NovelCover> = mutableListOf()

    fun getData(mode: LoadMode) {
        viewModelScope.launch(Dispatchers.IO) {
            if (mode == LoadMode.REFRESH) {
                currentIndex = 0
                pager.clear()
            }
            ++currentIndex
            val discovery = features.features(source).discovery
                ?: return@launch
            discovery.completion(currentIndex)
                .onSuccess { success ->
                    pager.addAll(success.curPage)
                    maxNum = success.maxNum
                    sendEvent(Event.LoadSuccessEvent, "event_completion_fragment")
                }.onFailure {
                    --currentIndex
                    sendEvent(
                        Event.NetworkErrorEvent(it.toUserMessage()),
                        "event_completion_fragment"
                    )
                }
        }
    }

    fun haveMore() = maxNum == null || currentIndex < maxNum!!

}
