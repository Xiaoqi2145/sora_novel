package com.cyh128.hikari_novel

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cyh128.hikari_novel.databinding.FragmentNovelInfoContentBinding
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.junit.Test

@RunWith(AndroidJUnit4::class)
class NovelInfoLayoutTest {
    @Test
    fun phoneAndTabletCatalogInflateAndMeasureWithoutNetwork() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for (width in listOf(360, 720)) {
                val configuration = Configuration().apply {
                    smallestScreenWidthDp = width
                    screenWidthDp = width
                }
                val context = ContextThemeWrapper(
                    instrumentation.targetContext.createConfigurationContext(configuration),
                    R.style.Theme_HikariNovel_GalIsland
                )
                val binding = FragmentNovelInfoContentBinding.inflate(LayoutInflater.from(context))
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, binding.ervFNovelInfoContent.layoutParams.height)
                val pixels = (width * context.resources.displayMetrics.density).toInt()
                binding.root.measure(
                    View.MeasureSpec.makeMeasureSpec(pixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
                )
                binding.root.layout(0, 0, pixels, 1600)
            }
        }
    }
}
