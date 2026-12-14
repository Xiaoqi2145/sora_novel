package com.cyh128.hikari_novel

import android.os.SystemClock
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.cyh128.hikari_novel.data.model.BookDetails
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.ui.main.MainActivity
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.tabs.TabLayout
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalLibrarySourceTest {
    @Test
    fun sameIdAndTitleRemainIndependentWithoutLogin() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<HikariApp>()
        val library = EntryPointAccessors.fromApplication(app, BiliNovelTestEntryPoint::class.java)
            .localLibraryRepository()
        val keys = NovelSource.entries.map { BookKey(it, "1876543210") }
        val details = BookDetails("同名测试", "", "", "", "", "", emptyList(), "")
        keys.forEach { assertNull(library.observe(it).first()) }
        try {
            keys.forEach { library.add(it, NovelInfo(details, source = it.source), "") }
            val ids = keys.map { it.storageId }
            assertEquals(2, library.observeAll().first().count { it.bookStorageId in ids })
            keys.forEach { key ->
                assertEquals(key.storageId, library.observeAll(key.source).first()
                    .single { it.bookStorageId in ids }.bookStorageId)
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    it.findViewById<NavigationBarView>(R.id.bnv_a_main).selectedItemId = R.id.bookshelfFragment
                }
                for (index in 1..2) {
                    scenario.awaitShelf {
                        val tabs = it.findViewById<TabLayout>(R.id.library_sources)
                        if (tabs?.isShown != true) return@awaitShelf false
                        tabs.getTabAt(index)!!.select()
                        true
                    }
                    scenario.awaitShelf {
                        val label = it.findViewById<TextView>(R.id.book_source)
                        label?.isShown == true && label.text == if (index == 1) "轻小说文库" else "哔哩轻小说"
                    }
                }
            }
            library.remove(keys.last())
            assertNull(library.observe(keys.last()).first())
            assertEquals(keys.first().storageId, library.observe(keys.first()).first()?.bookStorageId)
        } finally {
            keys.forEach { library.remove(it) }
        }
    }

    private fun ActivityScenario<MainActivity>.awaitShelf(check: (MainActivity) -> Boolean) {
        repeat(80) {
            var ready = false
            onActivity { ready = check(it) }
            if (ready) return
            SystemClock.sleep(50)
        }
        error("Local shelf did not display the selected source")
    }
}
