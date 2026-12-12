package com.cyh128.hikari_novel.ui.splash

import org.junit.Assert.assertEquals
import org.junit.Test

class SplashEntryTest {
    @Test
    fun firstLaunchStillShowsTheGuide() {
        assertEquals(SplashEntry.GUIDE, SplashEntry.decide(isFirstLaunch = true))
    }

    @Test
    fun returningUserEntersImmediately() {
        assertEquals(SplashEntry.APP, SplashEntry.decide(isFirstLaunch = false))
    }
}
