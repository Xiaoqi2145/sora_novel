package com.cyh128.hikari_novel.ui.detail.comment.reply

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.Reply
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.util.ResourceUtil
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReplyViewModel @Inject constructor(
    private val features: ProviderFeatureRegistry
) : ViewModel() {
    private var currentIndex: Int = 0
    var maxNum: Int? = null //总页数
        private set

    val pager: MutableList<Reply> = mutableListOf()

    fun getReply(book: BookKey, url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            ++currentIndex
            val comments = features.features(book).comments
            if (comments == null) {
                sendEvent(
                    Event.NetworkErrorEvent(
                        ResourceUtil.getString(R.string.comments_not_supported)
                    ),
                    "event_reply_fragment"
                )
                return@launch
            }
            comments.getReplies(book, url, currentIndex)
                .onSuccess { success ->
                    pager.addAll(success.curPage)
                    maxNum = success.maxNum
                    sendEvent(Event.LoadSuccessEvent,"event_reply_fragment")
                }.onFailure { failure ->
                    --currentIndex
                    sendEvent(Event.NetworkErrorEvent(failure.message),"event_reply_fragment")
                }
        }
    }

    fun haveMore() = maxNum == null || currentIndex < maxNum!!
}
