package com.cyh128.hikari_novel.ui.splash

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.repository.AppRepository
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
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
    private val wenku8CookieJar: Wenku8CookieJar
) : ViewModel() {
    private val _loggingInText = MutableLiveData<String>()
    val loggingInText: LiveData<String> = _loggingInText

    fun isNotLoggedIn(): Boolean = !wenku8Repository.hasStoredLogin()

    fun isOnline() {
        viewModelScope.launch(Dispatchers.IO) {
            wenku8Repository.isOnline()
                .onSuccess {
                    sendEvent(Event.LogInSuccessEvent, "event_splash_activity")
                }.onFailure {
                    wenku8CookieJar.clear()
                    wenku8Repository.clearLoginInfo()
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
