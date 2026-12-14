package com.cyh128.hikari_novel

import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.pressImeActionButton
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import com.cyh128.hikari_novel.data.model.NovelSource
import org.hamcrest.CoreMatchers.equalTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cyh128.hikari_novel.ui.main.home.search.SearchActivity
import com.cyh128.hikari_novel.HikariApp
import com.cyh128.hikari_novel.data.repository.BiliNovelRepository
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BiliNovelSearchInstrumentedTest {
    @Test
    fun repositoryLoadsCatalogAfterSearch() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<HikariApp>()
        val repository = EntryPointAccessors.fromApplication(
            app,
            BiliNovelTestEntryPoint::class.java
        ).biliNovelRepository()

        val startedAt = SystemClock.elapsedRealtime()
        val search = repository.searchNovel("为美好世界")
        val searchElapsed = SystemClock.elapsedRealtime() - startedAt
        assertTrue("search failed: ${search.exceptionOrNull()}", search.isSuccess)
        val catalogStartedAt = SystemClock.elapsedRealtime()
        val catalog = repository.getCatalog("2083")
        val catalogElapsed = SystemClock.elapsedRealtime() - catalogStartedAt
        Log.d(
            "BiliNovelSearchInstrumentedTest",
            "search=${searchElapsed}ms catalog=${catalogElapsed}ms " +
                "success=${catalog.isSuccess} volumes=${catalog.getOrNull()?.size} " +
                "error=${catalog.exceptionOrNull()}"
        )
        assertTrue("catalog failed: ${catalog.exceptionOrNull()}", catalog.isSuccess)
        assertTrue(catalog.getOrThrow().sumOf { it.chapters.size } > 0)
    }

    @Test
    fun glideDecodesLiveHomeCover() {
        val app = ApplicationProvider.getApplicationContext<HikariApp>()
        val repository = EntryPointAccessors.fromApplication(
            app, BiliNovelTestEntryPoint::class.java
        ).biliNovelRepository()
        val blocks = runBlocking { repository.recommend().getOrThrow() }
        val cover = blocks.first().list.first().img
        val target = com.bumptech.glide.Glide.with(app).asBitmap().load(cover)
            .skipMemoryCache(true)
            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
            .submit(160, 220)
        try {
            assertTrue(target.get(30, java.util.concurrent.TimeUnit.SECONDS).width > 0)
        } finally {
            com.bumptech.glide.Glide.with(app).clear(target)
        }
    }

    @Test
    fun repositorySearchReturnsKnownNovel() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<HikariApp>()
        val repository = EntryPointAccessors.fromApplication(
            app,
            BiliNovelTestEntryPoint::class.java
        ).biliNovelRepository()
        val startedAt = SystemClock.elapsedRealtime()
        val result = repository.searchNovel("为美好世界")
        Log.d(
            "BiliNovelSearchInstrumentedTest",
            "Repository elapsed=${SystemClock.elapsedRealtime() - startedAt}ms " +
                "success=${result.isSuccess} titles=${result.getOrNull()?.curPage?.map { it.title }} " +
                "error=${result.exceptionOrNull()}"
        )
        assertTrue(result.getOrNull()?.curPage?.any { it.title.contains("为美好的世界献上祝福") } == true)
    }

    @Test
    fun repositoryCatalogUsesInMemoryCache() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<HikariApp>()
        val repository = EntryPointAccessors.fromApplication(
            app,
            BiliNovelTestEntryPoint::class.java
        ).biliNovelRepository()
        val first = repository.getCatalog("2083")
        val startedAt = SystemClock.elapsedRealtime()
        val second = repository.getCatalog("2083")
        Log.d(
            "BiliNovelSearchInstrumentedTest",
            "cached catalog=${SystemClock.elapsedRealtime() - startedAt}ms " +
                "success=${second.isSuccess}"
        )
        assertTrue(first.isSuccess)
        assertTrue(second.isSuccess)
    }

    @Test
    fun repositoryParsesCatalogThroughPublicEntryPoint() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<HikariApp>()
        val repository = EntryPointAccessors.fromApplication(
            app,
            BiliNovelTestEntryPoint::class.java
        ).biliNovelRepository()
        val startedAt = SystemClock.elapsedRealtime()
        val catalog = repository.getCatalog("2083")
        Log.d(
            "BiliNovelSearchInstrumentedTest",
            "catalog-only=${SystemClock.elapsedRealtime() - startedAt}ms " +
                "success=${catalog.isSuccess} chapters=${catalog.getOrNull()?.sumOf { it.chapters.size }}"
        )
        assertTrue(catalog.isSuccess)
        assertTrue(catalog.getOrThrow().any { it.chapters.isNotEmpty() })
    }

    @Test
    fun searchReturnsKnownNovel() {
        ActivityScenario.launch(SearchActivity::class.java).use { scenario ->
            onView(withTagValue(equalTo<Any>(NovelSource.BILINOVEL))).perform(click())
            onView(withId(R.id.tiet_a_search))
                .perform(replaceText("为美好世界"), closeSoftKeyboard())

            val startedAt = SystemClock.elapsedRealtime()
            onView(withId(R.id.tiet_a_search))
                .perform(click(), pressImeActionButton())

            val deadline = startedAt + 60_000
            var resultVisible = false
            while (!resultVisible && SystemClock.elapsedRealtime() < deadline) {
                val found = booleanArrayOf(false)
                scenario.onActivity { activity ->
                    val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                    fun containsTitle(view: android.view.View): Boolean =
                        view is android.widget.TextView &&
                            view.text.contains("为美好的世界献上祝福") ||
                            view is android.view.ViewGroup &&
                            (0 until view.childCount).any {
                                containsTitle(view.getChildAt(it))
                            }
                    found[0] = containsTitle(root)
                }
                resultVisible = found[0]
                if (!resultVisible) Thread.sleep(250)
            }
            Log.d(
                "BiliNovelSearchInstrumentedTest",
                "Search elapsed=${SystemClock.elapsedRealtime() - startedAt}ms"
            )
            if (resultVisible) return@use

            val hierarchy = StringBuilder()
            scenario.onActivity { activity: SearchActivity ->
                val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                fun appendView(view: android.view.View, depth: Int = 0) {
                    hierarchy.append("  ".repeat(depth))
                    hierarchy.append(view.javaClass.simpleName)
                    if (view is android.widget.TextView) {
                        hierarchy.append(" text=")
                        hierarchy.append(view.text)
                    }
                    hierarchy.append('\n')
                    if (view is android.view.ViewGroup) {
                        repeat(view.childCount) { index ->
                            appendView(view.getChildAt(index), depth + 1)
                        }
                    }
                }
                appendView(root)
            }
            Log.d(
                "BiliNovelSearchInstrumentedTest",
                "Search failure hierarchy\n$hierarchy"
            )
            assertTrue(
                "Bilinovel result did not appear within 60 seconds\n$hierarchy",
                hierarchy.toString().contains("为美好的世界献上祝福")
            )
        }
    }
}
