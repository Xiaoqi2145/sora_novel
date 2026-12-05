package com.cyh128.hikari_novel.ui.main.home.recommend

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.cyh128.hikari_novel.base.BaseFragment
import com.cyh128.hikari_novel.data.model.HomeBlock
import com.cyh128.hikari_novel.data.model.ListViewType
import com.cyh128.hikari_novel.databinding.FragmentRecommendBinding
import com.cyh128.hikari_novel.databinding.ItemRecommendSectionBinding
import com.cyh128.hikari_novel.ui.detail.NovelInfoActivity
import com.cyh128.hikari_novel.ui.main.HomeBlockAdapter
import com.cyh128.hikari_novel.ui.other.NovelGridLayoutManager
import com.cyh128.hikari_novel.util.startActivity
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class RecommendFragment : BaseFragment<FragmentRecommendBinding>() {
    private val viewModel by lazy { ViewModelProvider(requireActivity())[RecommendViewModel::class.java] }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.srlFRecommend.setOnRefreshListener(viewModel::refresh)
        var shownBlocks: List<HomeBlock>? = null
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            binding.srlFRecommend.isRefreshing = state.refreshing
            binding.tvFRecommendStatus.text = state.message
            binding.tvFRecommendStatus.isVisible = state.message != null
            if (shownBlocks != state.blocks) {
                showContent(state.blocks)
                shownBlocks = state.blocks
            }
        }
    }

    private fun showContent(blocks: List<HomeBlock>) {
        val sections = binding.llFRecommendSections
        val listViewType = viewModel.listViewType
        sections.removeAllViews()
        blocks.forEach { block ->
            val section = ItemRecommendSectionBinding.inflate(layoutInflater, sections, false)
            section.tvIRecommendTitle.text = block.title
            section.rvIRecommendBlock.apply {
                layoutManager = if (listViewType == ListViewType.Linear) {
                    LinearLayoutManager(context)
                } else {
                    NovelGridLayoutManager(context)
                }
                adapter = HomeBlockAdapter(block, listViewType) { book ->
                    startActivity<NovelInfoActivity> { putExtra("aid", book.storageId) }
                }
            }
            sections.addView(section.root)
        }
    }
}
