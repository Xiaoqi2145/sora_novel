package com.cyh128.hikari_novel.ui.main.bookshelf

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseFragment
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.databinding.FragmentBookshelfBinding
import com.cyh128.hikari_novel.ui.main.bookshelf.search.BookshelfSearchActivity
import com.cyh128.hikari_novel.ui.splash.LoginActivity
import com.cyh128.hikari_novel.util.startActivity
import com.drake.channel.receiveEvent
import com.drake.channel.sendEvent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class BookshelfFragment : BaseFragment<FragmentBookshelfBinding>() {
    private val viewModel by lazy { ViewModelProvider(requireActivity())[BookshelfViewModel::class] }

    /**
     * The progress dialog shown while a manual sync runs.
     *
     * Nullable because the sync can fail before the dialog is ever created, and
     * because the failure path has to dismiss it: it is deliberately
     * non-cancelable, so leaving it up would trap the user behind a dialog with
     * no way out.
     */
    private var syncingDialog: AlertDialog? = null

    private val tabTexts = listOf(
        R.string.local_library,
        R.string.default_bookshelf,
        R.string.first_bookshelf,
        R.string.second_bookshelf,
        R.string.third_bookshelf,
        R.string.fourth_bookshelf,
        R.string.fifth_bookshelf
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        receiveEvent<Event>("event_bookshelf_fragment") { event ->
            when (event) {
                Event.LoadSuccessEvent -> {
                    Toast.makeText(context, getString(R.string.sync_completed), Toast.LENGTH_SHORT).show()
                    syncingDialog?.dismiss()
                    syncingDialog = null
                }

                Event.LoginRequiredEvent -> {
                    syncingDialog?.dismiss()
                    syncingDialog = null
                    showLoginRequired()
                }

                is Event.NetworkErrorEvent -> {
                    syncingDialog?.dismiss()
                    syncingDialog = null
                    MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(R.string.network_error)
                        .setIcon(R.drawable.ic_error)
                        .setMessage(event.msg)
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }

                else -> {}
            }
        }

        initView()
        initListener()
    }

    private fun initView() {
        binding.vpFBookshelf.adapter = object : FragmentStateAdapter(childFragmentManager, lifecycle) {
            override fun getItemCount(): Int = tabTexts.size
            override fun createFragment(position: Int): Fragment = BookshelfContentFragment().apply {
                arguments = Bundle().apply {
                    putInt(
                        "classId",
                        if (position == 0) {
                            BookshelfContentFragment.LOCAL_LIBRARY_TAB
                        } else {
                            position - 1
                        }
                    )
                }
            }
        }

        fun updateRemoteActions(position: Int) {
            val menu = binding.tbFBookshelf.menu
            menu.findItem(R.id.menu_f_bookshelf_edit).isVisible = position != 0
            menu.findItem(R.id.menu_f_bookshelf_sync).isVisible = position != 0
        }
        updateRemoteActions(binding.vpFBookshelf.currentItem)
        binding.vpFBookshelf.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = updateRemoteActions(position)
        })

        TabLayoutMediator(binding.tlFBookshelf, binding.vpFBookshelf) { tab, position ->
            tab.text = getString(tabTexts[position])
        }.attach()
    }

    private fun initListener() {
        binding.tbFBookshelf.setOnMenuItemClickListener { menu ->
            when(menu.itemId) {
                R.id.menu_f_bookshelf_search -> {
                    startActivity<BookshelfSearchActivity>()
                    true
                }

                R.id.menu_f_bookshelf_download -> {
                    startActivity<DownloadActivity>()
                    true
                }

                R.id.menu_f_bookshelf_edit -> {
                    if (!viewModel.isLoggedIn()) {
                        showLoginRequired()
                        return@setOnMenuItemClickListener true
                    }
                    sendEvent(Event.EditBookshelfEvent, "event_bookshelf_list_fragment")
                    true
                }

                R.id.menu_f_bookshelf_sync -> {
                    if (!viewModel.isLoggedIn()) {
                        showLoginRequired()
                        return@setOnMenuItemClickListener true
                    }
                    syncingDialog = MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(R.string.sync)
                        .setMessage(getString(R.string.sync_tip))
                        .setCancelable(false)
                        .show()

                    viewModel.getAllBookshelf()
                    true
                }
                else -> throw IllegalArgumentException()
            }
        }

        binding.tbFBookshelfSelection.setNavigationOnClickListener {
            setSelectionToolbar(false)
            sendEvent(Event.ExitSelectionModeEvent, "event_bookshelf_list_fragment")
        }

        binding.tbFBookshelfSelection.setOnMenuItemClickListener { menu ->
            when (menu.itemId) {
                R.id.menu_f_bookshelf_select_all -> {
                    sendEvent(Event.SelectAllEvent, "event_bookshelf_list_fragment")
                    true
                }

                R.id.menu_f_bookshelf_deselect -> {
                    sendEvent(Event.DeselectEvent, "event_bookshelf_list_fragment")
                    true
                }

                R.id.menu_f_bookshelf_move -> {
                    sendEvent(Event.MoveNovelFromListEvent, "event_bookshelf_list_fragment")
                    true
                }

                R.id.menu_f_bookshelf_remove -> {
                    sendEvent(Event.RemoveNovelFromListEvent, "event_bookshelf_list_fragment")
                    true
                }

                else -> throw IllegalArgumentException()
            }
        }
    }

    private fun showLoginRequired() {
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.login_required)
            .setMessage(R.string.login_required_bookshelf)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.login) { _, _ ->
                startActivity<LoginActivity>()
            }
            .show()
    }

    fun setSelectionToolbar(value: Boolean) {
        binding.tbFBookshelfSelection.visibility = if (value) View.VISIBLE else View.INVISIBLE
        binding.tbFBookshelf.visibility = if (!value) View.VISIBLE else View.INVISIBLE
        binding.vpFBookshelf.isUserInputEnabled = !value
        // TabLayout 的首个子视图不保证是 ViewGroup，直接强转会崩溃。
        for (i in 0 until binding.tlFBookshelf.tabCount) {
            binding.tlFBookshelf.getTabAt(i)?.view?.isEnabled = !value
        }
    }
}
