package com.cyh128.hikari_novel.ui.main.home.recommend

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.data.model.HomeBlock
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.cyh128.hikari_novel.util.ResourceUtil
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal data class RecommendUiState(
    val blocks: List<HomeBlock> = emptyList(),
    val refreshing: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class RecommendViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val features: ProviderFeatureRegistry,
    savedState: SavedStateHandle
) : ViewModel() {
    private val source = NovelSource.valueOf(checkNotNull(savedState.get<String>("source")))
    private val state = MutableLiveData(RecommendUiState())
    internal val uiState: LiveData<RecommendUiState> = state

    val listViewType get() = appRepository.getListViewType()

    init {
        refresh()
    }

    fun refresh() {
        val previous = state.value ?: return
        if (previous.refreshing) return
        state.value = previous.copy(refreshing = true, message = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                features.features(source).recommendations?.recommend()
                    ?: Result.failure(UnsupportedOperationException())
            }
            state.value = result.fold(
                onSuccess = { blocks ->
                    RecommendUiState(
                        blocks = blocks,
                        message = if (blocks.isEmpty()) ResourceUtil.getString(R.string.empty_content) else null
                    )
                },
                onFailure = { failure ->
                    previous.copy(
                        message = failure.toUserMessage() ?: ResourceUtil.getString(R.string.network_error_msg)
                    )
                }
            )
        }
    }
}
