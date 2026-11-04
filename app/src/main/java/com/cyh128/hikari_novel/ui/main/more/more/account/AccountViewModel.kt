package com.cyh128.hikari_novel.ui.main.more.more.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.SignedInException
import com.cyh128.hikari_novel.data.model.TempSignInException
import com.cyh128.hikari_novel.data.model.UserInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.SourceException
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject


@HiltViewModel
class AccountViewModel @Inject constructor(
    private val features: ProviderFeatureRegistry
) : ViewModel() {
    lateinit var userInfo: UserInfo

    private fun account() = features.features(NovelSource.WENKU8).account

    fun isLoggedIn() = account()?.isLoggedIn() == true

    fun getUserInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val account = account() ?: return@launch
            account.getProfile()
                .onSuccess { success ->
                    userInfo = success
                    sendEvent(Event.LoadSuccessEvent,"event_account_activity")
                }.onFailure { failure ->
                    sendEvent(
                        Event.NetworkErrorEvent(failure.toUserMessage()),
                        "event_account_activity"
                    )
                }
        }
    }

    //退出账号，即清空用户名和密码
    fun clearLoginInfo() {
        // The MMKV copy and the OkHttp cookie jar are separate stores; clearing
        // only the former leaves the previous session on disk.
        account()?.logout()
    }

    fun signIn() {
        viewModelScope.launch(Dispatchers.IO) {
            account()?.signIn()
                ?.onSuccess {
                    sendEvent(Event.SignInSuccessEvent,"event_account_activity")
                }?.onFailure { failure ->
                    val cause = (failure as? SourceException)?.cause
                    when (cause) {
                        is TempSignInException ->
                            sendEvent(Event.TempSignInUnableEvent, "event_account_activity")
                        is SignedInException ->
                            sendEvent(Event.SignInFailureEvent, "event_account_activity")
                        else -> sendEvent(
                            Event.NetworkErrorEvent(failure.toUserMessage()),
                            "event_account_activity"
                        )
                    }
                }
        }
    }
}
