package com.cyh128.hikari_novel.ui.splash

/**
 * Start-up navigation must depend only on local state. A session refresh is
 * best-effort and can take the whole network call deadline, so it must never
 * decide whether the user can enter the app.
 */
internal enum class SplashEntry {
    GUIDE,
    APP;

    companion object {
        fun decide(isFirstLaunch: Boolean): SplashEntry = when {
            isFirstLaunch -> GUIDE
            else -> APP
        }
    }
}
