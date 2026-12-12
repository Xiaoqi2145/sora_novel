package com.cyh128.hikari_novel.ui.splash

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseActivity
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.databinding.ActivitySplashBinding
import com.cyh128.hikari_novel.ui.main.MainActivity
import com.cyh128.hikari_novel.util.startActivity
import com.drake.channel.receiveEvent
import com.trendyol.medusalib.navigator.MultipleStackNavigator
import com.trendyol.medusalib.navigator.NavigatorConfiguration
import com.trendyol.medusalib.navigator.transaction.NavigatorTransaction
import dagger.hilt.android.AndroidEntryPoint


@AndroidEntryPoint
@SuppressLint("CustomSplashScreen")
class SplashActivity : BaseActivity<ActivitySplashBinding>() {
    private val viewModel by lazy { ViewModelProvider(this)[SplashViewModel::class.java] }

    private val rootFragmentProvider: List<() -> Fragment> = listOf { LoggingInFragment() }

    val navigator = MultipleStackNavigator(
        supportFragmentManager,
        R.id.fcv_a_splash,
        rootFragmentProvider,
        navigatorConfiguration = NavigatorConfiguration(defaultNavigatorTransaction = NavigatorTransaction.ATTACH_DETACH)
    )

    override fun onSaveInstanceState(outState: Bundle) {
        navigator.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        navigator.initialize(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Only an explicit retry from the error screen uses this channel now.
        receiveEvent<Event>("event_splash_activity") { event ->
            when (event) {
                Event.LogInSuccessEvent -> enterApp()

                Event.AuthFailedEvent,
                Event.LogInFailureEvent,
                is Event.NetworkErrorEvent -> {
                    startFragment<LoginErrorFragment>()
                }

                else -> {}
            }
        }

        init()
    }

    private fun init() {
        viewModel.prepareStoredSession()
        when (SplashEntry.decide(viewModel.getIsFirstLaunch())) {
            SplashEntry.GUIDE -> startFragment<GuideFragment>()
            // A stored login is enough to open the app. Session validity is
            // checked when an account action needs it, so a slow site cannot
            // hold the launch screen for the whole 35-second call deadline.
            SplashEntry.APP -> enterApp()
        }
    }

    private fun enterApp() {
        startActivity<MainActivity> {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        overridePendingTransition(0, 0)
        finish()
    }

    inline fun <reified T : Fragment> startFragment(args: Bundle.() -> Unit = {}) {
        val fragment = T::class.java.getDeclaredConstructor().newInstance().apply {
            arguments = Bundle().apply(args)
        }
        navigator.start(fragment)
    }
}
