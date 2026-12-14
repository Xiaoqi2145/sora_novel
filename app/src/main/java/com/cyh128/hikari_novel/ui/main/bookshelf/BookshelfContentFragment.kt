package com.cyh128.hikari_novel.ui.main.bookshelf

import android.os.Bundle
import com.cyh128.hikari_novel.data.source.SourceCatalog
import com.google.android.material.tabs.TabLayout
import javax.inject.Inject
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseFragment
import com.cyh128.hikari_novel.data.model.BookshelfNovelInfo
import com.cyh128.hikari_novel.databinding.FragmentBookshelfContentBinding
import com.cyh128.hikari_novel.ui.other.EmptyView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlin.properties.Delegates

@AndroidEntryPoint
class BookshelfContentFragment : BaseFragment<FragmentBookshelfContentBinding>() {
    @Inject lateinit var catalog: SourceCatalog
    private val viewModel by lazy { ViewModelProvider(this)[BookshelfViewModel::class] }
    private var currentBookshelfId by Delegates.notNull<Int>()
    val displayList = mutableListOf<BookshelfNovelInfo>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        currentBookshelfId = requireArguments().getInt("classId")

        if (currentBookshelfId == LOCAL_LIBRARY_TAB) {
            bindLocalLibrary()
            return
        }

        //此处必须使用<Flow>.onEach{}.launchIn()方法，不要使用<Flow>.collect{}方法
        //否则当别的逻辑访问room数据库时，会误触发此处的collect()方法
        viewModel.getByClassIdFlow(currentBookshelfId).onEach { bookshelfEntityList ->
            lifecycle.withStarted {
                if (bookshelfEntityList.isNullOrEmpty()) {
                    showEmptyScreen()
                } else {
                    displayList.clear()
                    displayList.addAll(
                        bookshelfEntityList.map {
                            BookshelfNovelInfo(
                                aid = it.aid,
                                bid = it.bid,
                                img = it.img,
                                detailUrl = it.detailUrl,
                                title = it.title
                            )
                        }
                    )
                    showContentScreen()
                }
                lifecycleScope.launch {
                    binding.tvFBookshelfContent.text = getString(R.string.bookshelf_show, bookshelfEntityList?.size, viewModel.getAllFlow.take(1).first()?.size ,viewModel.maxCollection)
                }
            }
        }.launchIn(lifecycleScope)
    }

    private fun bindLocalLibrary() {
        val sources = catalog.sources
        binding.librarySources.apply {
            visibility = View.VISIBLE
            addTab(newTab().setText(R.string.all_sources), viewModel.librarySource.value == null)
            sources.forEach { addTab(newTab().setText(it.displayName), it.source == viewModel.librarySource.value) }
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    viewModel.librarySource.value = sources.getOrNull(tab.position - 1)?.source
                }
                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            })
        }
        viewModel.getLocalLibraryFlow().onEach { entries ->
            viewLifecycleOwner.lifecycle.withStarted {
                displayList.clear()
                if (entries.isEmpty()) {
                    showEmptyScreen()
                } else {
                    displayList.addAll(
                        entries.map {
                            BookshelfNovelInfo(
                                aid = it.bookStorageId,
                                bid = "",
                                img = it.coverUrl,
                                detailUrl = it.detailUrl,
                                title = it.title
                            )
                        }
                    )
                    showContentScreen()
                }
                binding.tvFBookshelfContent.text = getString(
                    R.string.local_library_show,
                    entries.size
                )
            }
        }.launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun showContentScreen() {
        childFragmentManager.beginTransaction().replace(
            R.id.fcv_f_bookshelf_content,
            BookshelfListFragment().apply {
                arguments = Bundle().apply { putInt("classId", currentBookshelfId) }
            }
        ).commit()
    }

    private fun showEmptyScreen() {
        childFragmentManager.beginTransaction().replace(
            R.id.fcv_f_bookshelf_content,
            EmptyView()
        ).commit()
    }

    companion object {
        const val LOCAL_LIBRARY_TAB = -1
    }
}
