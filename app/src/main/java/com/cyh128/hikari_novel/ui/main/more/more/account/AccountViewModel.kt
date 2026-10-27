package com.cyh128.hikari_novel.ui.main.more.more.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.SignedInException
import com.cyh128.hikari_novel.data.model.TempSignInException
import com.cyh128.hikari_novel.data.model.UserInfo
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.source.remote.Wenku8CookieJar
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject


@HiltViewModel
class AccountViewModel @Inject constructor(
    private val wenku8Repository: Wenku8Repository,
    private val wenku8CookieJar: Wenku8CookieJar
) : ViewModel() {
    lateinit var userInfo: UserInfo

    fun isLoggedIn() = wenku8Repository.hasStoredLogin()

    fun getUserInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            wenku8Repository.getUserInfo()
                .onSuccess { success ->
                    userInfo = success
                    sendEvent(Event.LoadSuccessEvent,"event_account_activity")
                }.onFailure { failure ->
                    sendEvent(Event.NetworkErrorEvent(failure.message),"event_account_activity")
                }
        }
    }

    //退出账号，即清空用户名和密码
    fun clearLoginInfo() {
        // The MMKV copy and the OkHttp cookie jar are separate stores; clearing
        // only the former leaves the previous session on disk.
        wenku8CookieJar.clear()
        wenku8Repository.clearLoginInfo()
    }

    fun signIn() {
        viewModelScope.launch(Dispatchers.IO) {
            wenku8Repository.loginWenku8Com()
                .onSuccess {
                    signInAfterLoggedIn()
                }.onFailure { failure ->
                    if (failure is TempSignInException) sendEvent(Event.TempSignInUnableEvent,"event_account_activity")
                    else sendEvent(Event.NetworkErrorEvent(failure.message),"event_account_activity")
                }
        }
    }

    private suspend fun signInAfterLoggedIn() {
        wenku8Repository.sign()
            .onSuccess {
                sendEvent(Event.SignInSuccessEvent,"event_account_activity")
            }.onFailure { failure ->
                if (failure is SignedInException) sendEvent(Event.SignInFailureEvent,"event_account_activity")
                else sendEvent(Event.NetworkErrorEvent(failure.message),"event_account_activity")
            }
    }
}
