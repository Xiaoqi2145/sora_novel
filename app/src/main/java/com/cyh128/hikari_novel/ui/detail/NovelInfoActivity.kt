package com.cyh128.hikari_novel.ui.detail

import android.os.Bundle
import android.view.Menu
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseActivity
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.source.toUserMessage
import com.cyh128.hikari_novel.databinding.ActivityNovelInfoBinding
import com.cyh128.hikari_novel.util.openUrl
import com.drake.channel.receiveEvent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint


@AndroidEntryPoint
class NovelInfoActivity : BaseActivity<ActivityNovelInfoBinding>() {
    private val viewModel by lazy { ViewModelProvider(this)[NovelInfoViewModel::class.java] }

    fun isLoggedIn(): Boolean = viewModel.isLoggedIn()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel.configureSource(intent.getStringExtra("aid")!!)

        setSupportActionBar(binding.tbANovelInfo)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.tbANovelInfo.setNavigationOnClickListener { finish() }

        receiveEvent<Event>("event_novel_info_activity") { event ->
            //防止在重复创建此Activity时，已入栈的的同类型Activity接收到Event
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@receiveEvent

            when (event) {
                is Event.NetworkErrorEvent -> {
                    MaterialAlertDialogBuilder(this@NovelInfoActivity)
                        .setTitle(R.string.network_error)
                        .setIcon(R.drawable.ic_error)
                        .setMessage(event.msg)
                        .setCancelable(false)
                        .setPositiveButton(R.string.ok) { _, _ -> }
                        .show()
                }

                else -> {}
            }
        }

        initListener()
        binding.detailStatus.retry.setOnClickListener { viewModel.retryDetail() }
        viewModel.detailResult.observe(this) { result ->
            binding.lpiANovelInfo.isVisible = result == null
            binding.detailStatus.root.isVisible = result?.isFailure == true
            binding.fcvANovelInfo.isVisible = result?.isSuccess == true
            result?.onFailure { failure ->
                binding.detailStatus.message.text = failure.toUserMessage() ?: getString(R.string.network_error_msg)
            }?.onSuccess {
                if (supportFragmentManager.findFragmentById(R.id.fcv_a_novel_info) == null) {
                    toNovelInfoContentScreen()
                }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_act_novel_info, menu)
        return true
    }

    private fun initListener() {
        binding.tbANovelInfo.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.menu_open_in_browser -> {
                    openUrl(viewModel.novelUrl)
                    true
                }

                R.id.menu_clear_all_reading_history -> {
                    MaterialAlertDialogBuilder(this@NovelInfoActivity)
                        .setTitle(R.string.delete)
                        .setMessage(R.string.delete_all_reading_history_tip)
                        .setIcon(R.drawable.ic_delete_forever)
                        .setNegativeButton(R.string.no, null)
                        .setPositiveButton(R.string.yes) { _, _ ->
                            viewModel.deleteAllReadHistory()
                        }
                        .show()
                    true
                }

                else -> false
            }
        }

    }

    private fun toNovelInfoContentScreen() {
        supportFragmentManager.beginTransaction().replace(
            R.id.fcv_a_novel_info,
            NovelInfoContentFragment()
        ).commit()
    }
}
