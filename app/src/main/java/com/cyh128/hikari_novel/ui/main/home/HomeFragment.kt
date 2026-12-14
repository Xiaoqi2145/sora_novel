package com.cyh128.hikari_novel.ui.main.home

import android.os.Bundle
import androidx.core.view.isVisible
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.ProviderFeatureRegistry
import com.cyh128.hikari_novel.data.source.SourceCatalog
import com.google.android.material.tabs.TabLayout
import javax.inject.Inject
import android.view.View
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseFragment
import com.cyh128.hikari_novel.databinding.FragmentHomeBinding
import com.cyh128.hikari_novel.ui.main.home.category.CategoryFragment
import com.cyh128.hikari_novel.ui.main.home.completion.CompletionFragment
import com.cyh128.hikari_novel.ui.main.home.ranking.RankingFragment
import com.cyh128.hikari_novel.ui.main.home.recommend.RecommendFragment
import com.cyh128.hikari_novel.ui.main.home.search.SearchActivity
import com.cyh128.hikari_novel.util.startActivity
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class HomeFragment : BaseFragment<FragmentHomeBinding>() {
    @Inject lateinit var catalog: SourceCatalog
    @Inject lateinit var features: ProviderFeatureRegistry
    private var mediator: TabLayoutMediator? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val prefs = requireContext().getSharedPreferences("discovery", 0)
        val sources = catalog.sources.filter { features.features(it.source).hasDiscovery }
        var selected = sources.firstOrNull { it.source.name == prefs.getString("source", null) }
            ?: sources.first()
        val pages = HomePages(this, selected.source, features)
        binding.vpFHome.adapter = pages
        mediator = TabLayoutMediator(binding.tlFHome, binding.vpFHome) { tab, position ->
            tab.setText(pages.sections[position].label)
        }.also { it.attach() }
        binding.tlFHome.isVisible = pages.itemCount > 1
        binding.homeSources.apply {
            sources.forEach { addTab(newTab().setText(it.displayName), it == selected) }
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    selected = sources[tab.position]
                    prefs.edit().putString("source", selected.source.name).apply()
                    pages.switchTo(selected.source)
                    binding.vpFHome.setCurrentItem(0, false)
                    binding.tlFHome.isVisible = pages.itemCount > 1
                }
                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            })
        }
        binding.tbFHome.setOnMenuItemClickListener {
            if (it.itemId != R.id.menu_f_home_search) return@setOnMenuItemClickListener false
            val source = selected.source.name
            startActivity<SearchActivity> { putExtra("source", source) }
            true
        }
    }

    override fun onDestroyView() {
        mediator?.detach()
        mediator = null
        binding.vpFHome.adapter = null
        super.onDestroyView()
    }
}

private enum class Section(val label: Int, val create: () -> Fragment) {
    RECOMMEND(R.string.recommendation, ::RecommendFragment),
    CATEGORY(R.string.category, ::CategoryFragment),
    RANKING(R.string.ranking, ::RankingFragment),
    COMPLETION(R.string.completion, ::CompletionFragment)
}

private class HomePages(
    host: Fragment,
    private var source: NovelSource,
    private val registry: ProviderFeatureRegistry
) : FragmentStateAdapter(host.childFragmentManager, host.viewLifecycleOwner.lifecycle) {
    var sections = sectionsFor(source)
        private set

    private fun sectionsFor(source: NovelSource) = buildList {
        val features = registry.features(source)
        if (features.recommendations != null) add(Section.RECOMMEND)
        if (features.discovery != null) addAll(listOf(Section.CATEGORY, Section.RANKING, Section.COMPLETION))
    }

    fun switchTo(next: NovelSource) {
        source = next
        sections = sectionsFor(next)
        notifyDataSetChanged()
    }

    override fun getItemCount() = sections.size
    override fun getItemId(position: Int) = source.ordinal * 100L + sections[position].ordinal
    override fun containsItem(itemId: Long) = sections.indices.any { getItemId(it) == itemId }
    override fun createFragment(position: Int) = sections[position].create().apply {
        arguments = Bundle().apply { putString("source", this@HomePages.source.name) }
    }
}
