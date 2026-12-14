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
import com.cyh128.hikari_novel.util.openUrl
import com.cyh128.hikari_novel.ui.other.EmptyView
import com.cyh128.hikari_novel.ui.other.LoadingView
import com.cyh128.hikari_novel.base.BaseFragment
import com.cyh128.hikari_novel.databinding.ViewMessageBinding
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

        val author = intent.getStringExtra("author")
        val initialSource = savedInstanceState?.getString("source") ?: intent.getStringExtra("source")
        viewModel.searchSource = viewModel.sources().firstOrNull { it.source.name == initialSource }
            ?.source ?: viewModel.sources().first().source
        initListener()
        initSources()
        observeInitialResult()

        if (savedInstanceState == null && author != null && viewModel.capabilities().searchAuthor) {
            binding.cASearchByAuthor.isChecked = true
            setEditText(author)
            search(author)
        } else if (savedInstanceState == null) { //避免直接搜索时弹出输入法挡视线
            //弹起键盘
            showSoftInput()
        }

        viewModel.getSearchHistory() //获取搜索历史记录
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("source", viewModel.searchSource.name)
        super.onSaveInstanceState(outState)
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

        binding.bASearchImportBookUrl.setOnClickListener {
            val input = com.google.android.material.textfield.TextInputEditText(this).apply {
                hint = getString(R.string.import_book_url_hint)
                inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
                maxLines = 3
                setPadding(32, 24, 32, 24)
            }
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.import_book_url)
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm) { _, _ ->
                    val url = input.text?.toString()?.trim().orEmpty()
                    val book = viewModel.resolveImportedUrl(url)
                    if (book == null) {
                        Snackbar.make(
                            binding.root,
                            R.string.import_book_url_invalid,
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
            val next = chip?.tag as? NovelSource ?: return@setOnCheckedStateChangeListener
            val changed = next != viewModel.searchSource
            viewModel.searchSource = next
            val capabilities = viewModel.capabilities()
            binding.tbASearch.subtitle = chip.text
            binding.cASearchByNovelTitle.isEnabled = capabilities.searchTitle
            binding.cASearchByAuthor.isEnabled = capabilities.searchAuthor
            // A selection-required group rejects unchecking its last selected chip.
            when {
                !capabilities.searchAuthor -> binding.cgASearchMode.check(R.id.c_a_search_by_novel_title)
                !capabilities.searchTitle -> binding.cgASearchMode.check(R.id.c_a_search_by_author)
            }
            if (changed && viewModel.hasQuery) search(viewModel.keyword)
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
            if (description.source == viewModel.searchSource) group.check(chip.id)
        }
    }

    fun retryLastQuery() {
        if (viewModel.hasQuery) search(viewModel.keyword)
        else search(binding.tietASearch.text.toString())
    }

    fun search(keyword: String) {
        binding.tlASearch.error = null
        if (keyword.isEmpty()) {
            binding.tlASearch.error = getString(R.string.not_null)
            return
        }

        viewModel.resolveImportedUrl(keyword)?.let { book ->
            startActivity<NovelInfoActivity> { putExtra("aid", book.storageId) }
            return
        }
        viewModel.keyword = keyword
        viewModel.searchMode =
            if (this.binding.cASearchByNovelTitle.isChecked) {
                SearchField.TITLE
            } else {
                SearchField.AUTHOR
            }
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
            SearchFailureView().apply {
                arguments = Bundle().apply {
                    putString("msg", msg)
                    putString("url", viewModel.searchPageUrl)
                }
            }
        ).commit()
    }
}


class SearchFailureView : BaseFragment<ViewMessageBinding>() {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvVMessage.text = requireArguments().getString("msg")
        binding.retrySearch.visibility = View.VISIBLE
        binding.retrySearch.setOnClickListener {
            val activity = requireActivity() as SearchActivity
            activity.retryLastQuery()
        }
        requireArguments().getString("url")?.let { url ->
            binding.browserSearch.visibility = View.VISIBLE
            binding.browserSearch.setOnClickListener {
                try {
                    openUrl(url)
                } catch (_: android.content.ActivityNotFoundException) {
                    Snackbar.make(view, url, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }
}
