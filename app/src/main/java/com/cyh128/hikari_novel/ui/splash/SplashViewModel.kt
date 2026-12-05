package com.cyh128.hikari_novel.ui.splash

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.cyh128.hikari_novel.data.source.remote.Wenku8CookieJar
import com.drake.channel.sendEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject


@HiltViewModel
class SplashViewModel @Inject constructor(
    private val wenku8Repository: Wenku8Repository,
    private val appRepository: AppRepository,
    private val wenku8CookieJar: Wenku8CookieJar,
    private val features: ProviderFeatureRegistry
) : ViewModel() {
    private val _loggingInText = MutableLiveData<String>()
    val loggingInText: LiveData<String> = _loggingInText

    private fun account() = features.features(NovelSource.WENKU8).account

    fun isNotLoggedIn(): Boolean = account()?.isLoggedIn() != true

    fun isOnline() {
        viewModelScope.launch(Dispatchers.IO) {
            account()?.refreshSession()?.onSuccess { online ->
                if (online) {
                    sendEvent(Event.LogInSuccessEvent, "event_splash_activity")
                } else {
                    wenku8CookieJar.clear()
                    account()?.logout()
                    sendEvent(Event.LogInFailureEvent, "event_splash_activity")
                }
            }?.onFailure {
                // An unavailable site cannot tell us whether the session expired.
                sendEvent(Event.LogInFailureEvent, "event_splash_activity")
            }
        }
    }

    fun setLoggingInText(text: String) {
        viewModelScope.launch {
            _loggingInText.value = text
        }
    }

    //获取首次启动状态
    fun getIsFirstLaunch() = appRepository.getIsFirstLaunch()

    //设置首次启动状态
    fun setIsFirstLaunch(isFirstLaunch: Boolean) = appRepository.setIsFirstLaunch(isFirstLaunch)

}
