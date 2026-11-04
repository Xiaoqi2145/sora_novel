package com.cyh128.hikari_novel.ui.main.home.recommend

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.HomeBlock
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RecommendViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val features: ProviderFeatureRegistry
) : ViewModel() {
    var homeBlockList: List<HomeBlock>? = null

    val listViewType get() = appRepository.getListViewType()

    fun getData() {
        viewModelScope.launch(Dispatchers.IO) {
            val discovery = features.features(NovelSource.WENKU8).discovery
                ?: return@launch
            discovery.recommend()
                .onSuccess { success ->
                    homeBlockList = success
                    sendEvent(Event.LoadSuccessEvent, "event_recommend_view_model")
                }.onFailure { failure ->
                    sendEvent(
                        Event.NetworkErrorEvent(failure.toUserMessage()),
                        "event_recommend_view_model"
                    )
                }
        }
    }
}
