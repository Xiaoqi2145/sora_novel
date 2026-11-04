package com.cyh128.hikari_novel.ui.detail.comment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.data.model.Comment
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.LoadMode
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.util.ResourceUtil
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CommentViewModel @Inject constructor(
    private val features: ProviderFeatureRegistry
) : ViewModel() {
    var isDialogShown = false

    private var maxNum: Int? = null
    val list = mutableListOf<Comment>()

    private lateinit var book: BookKey
    private var currentIndex: Int = 0

    fun configure(book: BookKey) {
        this.book = book
    }

    fun getComment(mode: LoadMode) {
        viewModelScope.launch(Dispatchers.IO) {
            if (mode == LoadMode.REFRESH) {
                currentIndex = 0
                list.clear()
            }
            ++currentIndex
            val comments = features.features(book).comments
            if (comments == null) {
                sendEvent(
                    Event.NetworkErrorEvent(
                        ResourceUtil.getString(R.string.comments_not_supported)
                    ),
                    "event_comment_activity"
                )
                return@launch
            }
            comments.getComments(book, currentIndex)
                .onSuccess { success ->
                    list.addAll(success.list)
                    maxNum = success.maxNum
                    sendEvent(Event.LoadSuccessEvent, "event_comment_activity")
                }.onFailure { failure ->
                    --currentIndex
                    sendEvent(Event.NetworkErrorEvent(failure.message), "event_comment_activity")
                }
        }
    }

    fun haveMore() = maxNum == null || currentIndex < maxNum!!
}
