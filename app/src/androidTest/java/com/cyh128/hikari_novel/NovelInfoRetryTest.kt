package com.cyh128.hikari_novel

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cyh128.hikari_novel.ui.detail.NovelInfoActivity
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import rxhttp.RxHttpPlugins
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class NovelInfoRetryTest {
    @Test
    fun deniedDetailAndCatalogRetryIndependentlyAcrossRecreation() {
        val original = RxHttpPlugins.getOkHttpClient()
        val details = AtomicInteger()
        val catalogs = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val isDetail = request.url.encodedPath == "/book/123.htm"
            val success = if (isDetail) details.incrementAndGet() > 1 else {
                catalogs.incrementAndGet()
                false
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (success) 200 else 403).message("fixture")
                .apply { if (!isDetail) header("Cf-Mitigated", "challenge") }
                .body((if (success) DETAIL else "forbidden").toResponseBody()).build()
        }.build()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, NovelInfoActivity::class.java).putExtra("aid", "123")
        try {
            RxHttpPlugins.init(client)
            ActivityScenario.launch<NovelInfoActivity>(intent).use { scenario ->
                scenario.awaitStatus(R.id.detail_status, R.string.http_code_403, retry = true)
                scenario.awaitStatus(R.id.catalog_status, R.string.wenku8_verification_required)
                scenario.recreate()
                scenario.awaitStatus(R.id.catalog_status, R.string.wenku8_verification_required, retry = true)
                scenario.awaitStatus(R.id.catalog_status, R.string.wenku8_verification_required)
                scenario.onActivity {
                    assertFalse(it.findViewById<View>(R.id.b_f_novel_info_content_download).isEnabled)
                }
                assertEquals(2, details.get())
                assertEquals(2, catalogs.get())
            }
        } finally {
            RxHttpPlugins.init(original)
        }
    }

    private fun ActivityScenario<NovelInfoActivity>.awaitStatus(id: Int, message: Int, retry: Boolean = false) {
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < deadline) {
            var found = false
            onActivity { activity ->
                val status = activity.findViewById<View>(id) ?: return@onActivity
                found = status.isShown && status.findViewById<TextView>(R.id.message).text == activity.getString(message)
                if (found && retry) status.findViewById<View>(R.id.retry).performClick()
            }
            if (found) return
            SystemClock.sleep(50)
        }
        error("Missing load status $id / $message")
    }

    private companion object {
        const val DETAIL = """<div id="content"><table><tr><td><span><b>Test</b></span></td></tr>
            <tr><td></td></tr><tr><td></td><td>name:Author</td><td>stat:Live</td><td>date:2025-01-01</td></tr></table>
            <table></table><table><tr><td></td><td><span>labels:Tag</span><span>heat:10 trending: 20</span>
            <span></span><span></span><span></span><span>Summary</span></td></tr></table></div>"""
    }
}
