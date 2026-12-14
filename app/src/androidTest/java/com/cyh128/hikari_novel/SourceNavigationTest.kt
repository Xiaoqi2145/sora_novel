package com.cyh128.hikari_novel

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager2.widget.ViewPager2
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.ui.main.MainActivity
import com.cyh128.hikari_novel.ui.main.home.search.SearchActivity
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.tabs.TabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceNavigationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun homeSwitchesSectionsAndRestoresSelection() {
        val prefs = context.getSharedPreferences("discovery", 0)
        val previous = prefs.getString("source", null)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val tabs = it.findViewById<TabLayout>(R.id.home_sources)
                    val pager = it.findViewById<ViewPager2>(R.id.vp_f_home)
                    tabs.getTabAt(0)!!.select()
                    assertEquals(4, pager.adapter!!.itemCount)
                    pager.setCurrentItem(2, false)
                    tabs.getTabAt(1)!!.select()
                    assertEquals(1, pager.adapter!!.itemCount)
                    assertEquals(0, pager.currentItem)
                }
                scenario.recreate()
                scenario.onActivity {
                    val tabs = it.findViewById<TabLayout>(R.id.home_sources)
                    assertEquals(1, tabs.selectedTabPosition)
                    tabs.getTabAt(0)!!.select()
                    assertEquals(4, it.findViewById<ViewPager2>(R.id.vp_f_home).adapter!!.itemCount)
                }
            }
        } finally {
            prefs.edit().putString("source", previous).apply()
        }
    }

    @Test
    fun searchFailureShowsRecoveryActionsAfterRecreation() {
        val intent = Intent(context, SearchActivity::class.java)
            .putExtra("source", NovelSource.BILINOVEL.name)
        ActivityScenario.launch<SearchActivity>(intent).use { scenario ->
            scenario.onActivity {
                it.supportFragmentManager.beginTransaction()
                    .replace(R.id.fcv_a_search, com.cyh128.hikari_novel.ui.main.home.search.SearchFailureView().apply {
                        arguments = android.os.Bundle().apply {
                            putString("msg", "HTTP 403")
                            putString("url", "https://www.bilinovel.net/search.html")
                        }
                    }).commitNow()
            }
            scenario.recreate()
            scenario.onActivity {
                assertTrue(it.findViewById<android.view.View>(R.id.retry_search).isShown)
                assertTrue(it.findViewById<android.view.View>(R.id.browser_search).isShown)
            }
        }
    }

    @Test
    fun searchHonorsSourceAndResetsUnsupportedAuthorMode() {
        val intent = Intent(context, SearchActivity::class.java)
            .putExtra("source", NovelSource.BILINOVEL.name)
        ActivityScenario.launch<SearchActivity>(intent).use { scenario ->
            scenario.onActivity {
                val group = it.findViewById<ChipGroup>(R.id.cg_a_search_source)
                val author = it.findViewById<Chip>(R.id.c_a_search_by_author)
                assertFalse(author.isEnabled)
                group.check(group.getChildAt(0).id)
                assertTrue(author.isEnabled)
                author.isChecked = true
                group.check(group.getChildAt(1).id)
                assertTrue(it.findViewById<Chip>(R.id.c_a_search_by_novel_title).isChecked)
                assertFalse(author.isChecked)
            }
        }
    }
}
