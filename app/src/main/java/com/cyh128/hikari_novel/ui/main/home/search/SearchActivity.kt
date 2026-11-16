package com.cyh128.hikari_novel.ui.main.home.search

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseActivity
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchField
import com.google.android.material.chip.Chip
import com.cyh128.hikari_novel.data.source.local.database.search_history.SearchHistoryEntity
import com.cyh128.hikari_novel.databinding.ActivitySearchBinding
import com.cyh128.hikari_novel.ui.detail.NovelInfoActivity
import com.cyh128.hikari_novel.util.startActivity
import com.cyh128.hikari_novel.ui.other.EmptyView
import com.cyh128.hikari_novel.ui.other.LoadingView
import com.cyh128.hikari_novel.ui.other.MessageView
import com.drake.channel.receiveEvent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class SearchActivity : BaseActivity<ActivitySearchBinding>() {
    private lateinit var searchHistoryChipAdapter: SearchHistoryChipAdapter
    private val viewModel by lazy { ViewModelProvider(this)[SearchViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setSupportActionBar(binding.tbASearch)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.tbASearch.setNavigationOnClickListener { finish() }

        var isFromOtherActivity = false

        intent.getStringExtra("author")?.let {//如果不为空，则说明是来自NovelInfoActivity的Intent
            binding.cASearchByAuthor.isChecked = true
            binding.tietASearch.setText(it)
            search(it)
            isFromOtherActivity = true
        }

        receiveEvent<Event>("event_search_activity") { event ->
            //防止在重复创建此Activity时，已入栈的的同类型Activity接收到Event
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@receiveEvent

            when (event) {
                Event.RefreshSearchHistoryEvent -> searchHistoryChipAdapter.notifyDataSetChanged()

                else -> {}
            }
        }

        //初始化搜索记录列表
        searchHistoryChipAdapter = SearchHistoryChipAdapter(
            list = viewModel.historyList,
            onItemClick = { text ->
                setEditText(text)
            }
        )
        binding.rvASearch.apply {
            layoutManager = LinearLayoutManager(
                context,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = searchHistoryChipAdapter
        }

        initListener()
        initSources()
        observeInitialResult()

        if (!isFromOtherActivity) { //避免直接搜索时弹出输入法挡视线
            //弹起键盘
            showSoftInput()
        }

        viewModel.getSearchHistory() //获取搜索历史记录
    }

    private fun observeInitialResult() {
        viewModel.initialResult.observe(this) { result ->
            when (result) {
                SearchViewModel.SearchInitialResult.Content -> showContentScreen()
                SearchViewModel.SearchInitialResult.Empty -> showEmptyScreen()
                is SearchViewModel.SearchInitialResult.Error -> showMessageScreen(result.message)
            }
        }
    }

    private fun initListener() {
        binding.tietASearch.apply {
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH && event == null) {
                    search(text.toString())
                }
                true
            }
        }

        binding.bASearchClearAllHistory.setOnClickListener {
            //删除所有搜索记录
            if (viewModel.historyList.isEmpty()) {
                Snackbar.make(it, R.string.no_history_can_clear_tip, Snackbar.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewModel.deleteAllSearchHistory()
        }

        binding.bASearchImportBilinovel.setOnClickListener {
            val input = com.google.android.material.textfield.TextInputEditText(this).apply {
                hint = getString(R.string.import_bilinovel_hint)
                inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
                maxLines = 3
                setPadding(32, 24, 32, 24)
            }
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.import_bilinovel)
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm) { _, _ ->
                    val url = input.text?.toString()?.trim().orEmpty()
                    val book = viewModel.resolveImportedUrl(url)
                    if (book == null) {
                        Snackbar.make(
                            binding.root,
                            R.string.import_bilinovel_invalid,
                            Snackbar.LENGTH_LONG
                        ).show()
                        return@setPositiveButton
                    }
                    startActivity<NovelInfoActivity> {
                        putExtra("aid", book.storageId)
                    }
                }
                .show()
        }

        binding.cgASearchSource.setOnCheckedStateChangeListener { group, _ ->
            val chip = group.findViewById<Chip>(group.checkedChipId)
            viewModel.searchSource = chip?.tag as? NovelSource ?: return@setOnCheckedStateChangeListener
            val capabilities = viewModel.capabilities()
            binding.cgASearchMode.isEnabled = capabilities.searchAuthor
            binding.cASearchByNovelTitle.isEnabled = capabilities.searchTitle
            binding.cASearchByAuthor.isEnabled = capabilities.searchAuthor
            if (!capabilities.searchTitle) {
                binding.cASearchByNovelTitle.isChecked = false
            }
            if (!capabilities.searchAuthor) {
                binding.cASearchByAuthor.isChecked = false
            }
            if (!binding.cASearchByNovelTitle.isChecked &&
                !binding.cASearchByAuthor.isChecked
            ) {
                binding.cASearchByNovelTitle.isChecked = capabilities.searchTitle
            }
        }
    }

    private fun initSources() {
        val group = binding.cgASearchSource
        group.removeAllViews()
        viewModel.sources().forEachIndexed { index, description ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = description.displayName
                tag = description.source
                isCheckable = true
                setEnsureMinTouchTargetSize(false)
            }
            group.addView(chip, index)
        }
        group.check((group.getChildAt(0) as Chip).id)
    }

    fun search(keyword: String) {
        binding.tlASearch.error = null
        if (keyword.isEmpty()) {
            binding.tlASearch.error = getString(R.string.not_null)
            return
        }

        viewModel.keyword = keyword
        viewModel.searchMode =
            if (this.binding.cASearchByNovelTitle.isChecked) {
                SearchField.TITLE
            } else {
                SearchField.AUTHOR
            }
        viewModel.searchSource = (binding.cgASearchSource.findViewById<Chip>(
            binding.cgASearchSource.checkedChipId
        )?.tag as? NovelSource) ?: NovelSource.WENKU8
        showLoadingScreen()
        viewModel.getData(true)

        hideSoftInput()

        //添加搜索历史记录
        viewModel.addOrReplaceSearchHistory(SearchHistoryEntity(keyword))
    }

    private fun setEditText(text: String) = binding.tietASearch.setText(text)

    private fun showSoftInput() {
        binding.tietASearch.requestFocus() //获取焦点
        //if (!imm.isActive()) //没有显示键盘，弹出
        val imm =
            binding.tietASearch.context.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.tietASearch, 0)
    }

    private fun hideSoftInput() {
        binding.tietASearch.clearFocus()
        val imm =
            binding.tietASearch.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(
            binding.tietASearch.windowToken,
            InputMethodManager.HIDE_NOT_ALWAYS
        )
    }

    private fun showContentScreen() {
        supportFragmentManager.beginTransaction().replace(
            R.id.fcv_a_search,
            SearchContentFragment()
        ).commit()
    }

    private fun showEmptyScreen() {
        supportFragmentManager.beginTransaction().replace(
            R.id.fcv_a_search,
            EmptyView()
        ).commit()
    }

    private fun showLoadingScreen() {
        supportFragmentManager.beginTransaction().replace(
            R.id.fcv_a_search,
            LoadingView()
        ).commit()
    }

    private fun showMessageScreen(msg: String?) {
        supportFragmentManager.beginTransaction().replace(
            R.id.fcv_a_search,
            MessageView().apply { arguments = Bundle().apply { putString("msg", msg) } }
        ).commit()
    }
}
