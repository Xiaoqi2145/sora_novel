package com.cyh128.hikari_novel.ui.detail

import android.os.Bundle
import android.text.Html
import android.view.View
import android.widget.Toast
import androidx.appcompat.content.res.AppCompatResources
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.base.BaseFragment
import com.cyh128.hikari_novel.data.model.Event
import com.cyh128.hikari_novel.data.model.ReadParcel
import com.cyh128.hikari_novel.data.model.ReaderOrientation
import com.cyh128.hikari_novel.databinding.FragmentNovelInfoContentBinding
import com.cyh128.hikari_novel.ui.detail.comment.CommentActivity
import com.cyh128.hikari_novel.ui.read.catalog.ReadChapterCatalogBottomSheet
import com.cyh128.hikari_novel.ui.main.home.search.SearchActivity
import com.cyh128.hikari_novel.ui.other.PhotoViewActivity
import com.cyh128.hikari_novel.ui.splash.LoginActivity
import com.cyh128.hikari_novel.util.startActivity
import com.cyh128.hikari_novel.util.openUrl
import com.drake.channel.receiveEvent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class NovelInfoContentFragment : BaseFragment<FragmentNovelInfoContentBinding>() {
    private val viewModel by lazy { ViewModelProvider(requireActivity())[NovelInfoViewModel::class.java] }

    private var chapterAdapter: NovelChapterListAdapter? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        receiveEvent<Event>("event_novel_info_content_fragment") { event ->
            when (event) {
                is Event.NovelInfoLoadedEvent -> {
                    applySourceCapabilities()
                }

                is Event.NovelCatalogLoadedEvent -> {
                    if (chapterAdapter == null && viewModel.hasCatalog()) {
                        buildChapterAdapter()
                    } else {
                        chapterAdapter?.notifyDataSetChanged()
                    }
                    binding.ervFNovelInfoContent.visibility = View.VISIBLE
                }

                is Event.NovelCatalogFailedEvent -> {
                    binding.ervFNovelInfoContent.visibility = View.GONE
                }

                Event.AddToBookshelfFailure -> {
                    MaterialAlertDialogBuilder(requireActivity())
                        .setIcon(R.drawable.ic_error)
                        .setTitle(R.string.add_novel_error)
                        .setMessage(R.string.add_novel_error_msg)
                        .setCancelable(false)
                        .setPositiveButton(R.string.ok) { _, _ -> }
                        .show()
                }

                Event.InBookshelfEvent -> {
                    applySourceCapabilities()
                    if (viewModel.supportsRemoteBookshelf()) setRemoveNovelButton()
                    binding.bFNovelInfoContentBookshelf.isEnabled = true
                }

                Event.LoginRequiredEvent -> {
                    binding.bFNovelInfoContentBookshelf.isEnabled = true
                    binding.bFNovelInfoContentVote.isEnabled = true
                    showLoginRequired()
                }

                Event.NotInBookshelfEvent -> {
                    applySourceCapabilities()
                    if (viewModel.supportsRemoteBookshelf()) {
                        setAddNovelButton()
                    }
                    binding.bFNovelInfoContentBookshelf.isEnabled = true
                }

                Event.LocalFavoriteChangedEvent -> {
                    binding.bFNovelInfoContentBookshelf.isEnabled = true
                }

                is Event.VoteSuccessEvent -> {
                    MaterialAlertDialogBuilder(requireActivity())
                        .setIcon(R.drawable.ic_recommend)
                        .setTitle(R.string.vote)
                        .setMessage(event.msg)
                        .setCancelable(false)
                        .setPositiveButton(R.string.ok) { _, _ -> }
                        .show()
                    binding.bFNovelInfoContentVote.isEnabled = true
                }

                else -> {}
            }
        }

        if (viewModel.novelInfo == null) { //防止activity重建后数据丢失
            viewModel.loadNovelAndChapter()
        } else {
            applySourceCapabilities()
            viewModel.isInBookshelf()
            initView()
            initListener()
            viewModel.loadCatalogIfNeeded()
        }
        viewModel.observeLocalFavorite().onEach { isFavorite ->
            setLocalFavoriteButton(isFavorite)
            binding.bFNovelInfoContentBookshelf.isEnabled = true
        }.launchIn(lifecycleScope)
    }

    private fun initView() {
        applySourceCapabilities()
        binding.apply {
            viewModel.novelInfo!!.also { nv ->
                tvFNovelInfoContentTitle.text = nv.title
                tvFNovelInfoContentAuthor.apply {
                    text = nv.author
                    setOnClickListener {
                        startActivity<SearchActivity> {
                            putExtra("author", nv.author)
                        }
                    }
                }

                nv.status.also { status ->
                    tvFNovelInfoContentStatus.text = status
                    if (status == "已完结") ivFNovelInfoContentStatus.setImageDrawable(
                        AppCompatResources.getDrawable(
                            requireContext(),
                            R.drawable.ic_done_all
                        )
                    )
                }
                tvFNovelInfoContentFinUpdate.text = nv.details.lastUpdated
                tvFNovelInfoContentHeat.text = nv.extras.heat.orEmpty()
                tvFNovelInfoContentTrending.text = nv.extras.trending.orEmpty()

                when (nv.extras.isAnimated) {
                    true -> {
                    tvFNovelInfoContentIsAnimated.text = getString(R.string.animated)
                    ivFNovelInfoContentAnim.setImageDrawable(
                        AppCompatResources.getDrawable(
                            requireContext(),
                            R.drawable.ic_live_tv
                        )
                    )
                    }
                    false -> {
                    tvFNovelInfoContentIsAnimated.text = getString(R.string.not_animated)
                    ivFNovelInfoContentAnim.setImageDrawable(
                        AppCompatResources.getDrawable(
                            requireContext(),
                            R.drawable.ic_tv_off
                        )
                    )
                    }
                    null -> {
                        tvFNovelInfoContentIsAnimated.text = getString(R.string.unknown)
                        ivFNovelInfoContentAnim.setImageDrawable(
                            AppCompatResources.getDrawable(
                                requireContext(),
                                R.drawable.ic_help
                            )
                        )
                    }
                }

                Glide.with(ivFNovelInfoContent)
                    .load(nv.imgUrl)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(ivFNovelInfoContent)

                etvFNovelInfoContent.setContent(
                    Html.fromHtml(
                        nv.descriptionHtml.ifBlank { nv.introduce },
                        Html.FROM_HTML_MODE_COMPACT
                    ).toString()
                )
                rvFNovelInfoContent.apply {
                    layoutManager =
                        LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
                    adapter = TagChipAdapter(nv.tag)
                }

            }

        }
        buildChapterAdapter()
    }

    private fun buildChapterAdapter() {
        if (!viewModel.hasCatalog() || chapterAdapter != null) {
            if (!viewModel.hasCatalog()) binding.ervFNovelInfoContent.visibility = View.INVISIBLE
            return
        }
        val catalog = viewModel.catalogOrNull() ?: return
        chapterAdapter = NovelChapterListAdapter(
            novel = catalog,
            onItemClick = { volumePos: Int, chapterPos: Int ->
                if (viewModel.readOrientation == ReaderOrientation.Vertical) {
                    startActivity<com.cyh128.hikari_novel.ui.read.vertical.ReadActivity> {
                        putExtra(
                            "data",
                            ReadParcel(catalog, volumePos, chapterPos, false)
                        )
                    }
                } else {
                    startActivity<com.cyh128.hikari_novel.ui.read.horizontal.ReadActivity> {
                        putExtra(
                            "data",
                            ReadParcel(catalog, volumePos, chapterPos, false)
                        )
                    }
                }
            },
            onButtonClick = { cid ->
                MaterialAlertDialogBuilder(requireActivity())
                    .setTitle(R.string.delete)
                    .setMessage(R.string.delete_reading_history_tip)
                    .setIcon(R.drawable.ic_delete_history)
                    .setNegativeButton(R.string.no, null)
                    .setPositiveButton(R.string.yes) { _, _ ->
                        viewModel.deleteReadHistory(cid)
                    }
                    .show()
            },
            onGroupItemChangeListener = { group, binding ->
                viewModel.getReadHistoryByVolumeFlow(group).onEach {
                    if (it.isNullOrEmpty()) {
                        binding.tvIChapterVcssCompleted.text = getString(R.string.unread)
                        binding.tvIChapterVcss.isEnabled = true
                        binding.tvIChapterVcssCompleted.isEnabled = true
                    } else if (it.size == catalog.volume[group].chapters.size) {
                        var isAllRead = false
                        it.forEach { entity -> isAllRead = entity.progressPercent == 100 }
                        if (isAllRead) {
                            binding.tvIChapterVcssCompleted.text = getString(R.string.completed_reading)
                            binding.tvIChapterVcss.isEnabled = false
                            binding.tvIChapterVcssCompleted.isEnabled = false
                        } else {
                            binding.tvIChapterVcssCompleted.text = getString(R.string.partly_completed_reading)
                            binding.tvIChapterVcss.isEnabled = true
                            binding.tvIChapterVcssCompleted.isEnabled = true
                        }
                    } else {
                        binding.tvIChapterVcssCompleted.text = getString(R.string.partly_completed_reading)
                        binding.tvIChapterVcss.isEnabled = true
                        binding.tvIChapterVcssCompleted.isEnabled = true
                    }
                }.launchIn(lifecycleScope)
            },
            onChildItemChangeListener = { group, child, binding ->
                viewModel.getReadHistoryByCidFlow(catalog.volume[group].chapters[child].cid).onEach {
                    if (it == null) {
                        binding.bIChapterCcss.visibility = View.INVISIBLE

                        binding.tvIChapterCcssCompleted.text = getString(R.string.unread)
                        binding.tvIChapterCcss.isEnabled = true
                        binding.tvIChapterCcssCompleted.isEnabled = true

                        binding.tvIChapterCcssLatest.text = null
                        return@onEach
                    } else if (it.progressPercent == 100) {
                        binding.bIChapterCcss.visibility = View.VISIBLE

                        binding.tvIChapterCcssCompleted.text = getString(R.string.completed_reading)
                        binding.tvIChapterCcss.isEnabled = false
                        binding.tvIChapterCcssCompleted.isEnabled = false
                    } else {
                        binding.bIChapterCcss.visibility = View.VISIBLE

                        binding.tvIChapterCcssCompleted.text = "${it.progressPercent}%"
                        binding.tvIChapterCcss.isEnabled = true
                        binding.tvIChapterCcssCompleted.isEnabled = true
                    }

                    if (it.isLatest) binding.tvIChapterCcssLatest.text = getString(R.string.last_read)
                    else binding.tvIChapterCcssLatest.text = null
                }.launchIn(lifecycleScope)
            }
        )

        binding.ervFNovelInfoContent.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = chapterAdapter
        }
    }

    private fun initListener() {
        binding.bFNovelInfoContentComment.setOnClickListener {
            if (viewModel.supportsComments() &&
                !(requireActivity() as? NovelInfoActivity)?.isLoggedIn().let { it == true }
            ) {
                showLoginRequired()
                return@setOnClickListener
            }
            startActivity<CommentActivity> {
                putExtra("aid", viewModel.aid)
            }
        }

        binding.bFNovelInfoContentBookshelf.setOnClickListener {
            it.isEnabled = false
            viewModel.addOrRemoveBook()
        }

        binding.bFNovelInfoContentVote.setOnClickListener {
            viewModel.voteNovel()
            binding.bFNovelInfoContentVote.isEnabled = false
        }

        binding.bFNovelInfoContentDownload.setOnClickListener {
            ReadChapterCatalogBottomSheet.newInstance(
                novel = viewModel.novel,
                currentVolumePos = 0,
                currentChapterPos = 0,
                allowDownload = viewModel.supportsChapterDownload(),
                coverUrl = viewModel.novelInfo?.imgUrl
            ).apply {
                onDownloadRequested = { refs ->
                    viewModel.enqueueDownloads(refs)
                    MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(R.string.download)
                        .setMessage(R.string.download_queued)
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }
            }.show(parentFragmentManager, "novel_download_catalog")
        }

        binding.bFNovelInfoContentSource.setOnClickListener {
            viewModel.novelUrl.takeIf { it.isNotBlank() }?.let(::openUrl)
        }

        binding.bFNovelInfoContentExportEpub.setOnClickListener { button ->
            val exportButton = button as android.widget.Button
            exportButton.isEnabled = false
            val progress = com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.export_epub)
                .setMessage(getString(R.string.exporting_epub))
                .setCancelable(false)
                .show()
            viewModel.exportEpub(
                onProgress = { completed, total ->
                    requireActivity().runOnUiThread {
                        progress.setMessage(
                            getString(R.string.exporting_epub_progress, completed, total)
                        )
                    }
                }
            ) { result ->
                progress.dismiss()
                exportButton.isEnabled = true
                result.onSuccess { file ->
                    MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(R.string.export_epub)
                        .setMessage(getString(R.string.export_epub_success, file.absolutePath))
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }.onFailure { error ->
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.export_epub_failed, error.message.orEmpty()),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        binding.ivFNovelInfoContent.setOnClickListener {
            startActivity<PhotoViewActivity> {
                putExtra("url", viewModel.novelInfo!!.imgUrl)
            }
        }
    }

    private fun applySourceCapabilities() {
        binding.bFNovelInfoContentBookshelf.visibility = View.VISIBLE
        binding.bFNovelInfoContentVote.visibility =
            if (viewModel.supportsVote()) View.VISIBLE else View.GONE
        binding.bFNovelInfoContentComment.visibility =
            if (viewModel.supportsComments()) View.VISIBLE else View.GONE
    }

    private fun showLoginRequired() {
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.login_required)
            .setMessage(R.string.login_required_action)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.login) { _, _ ->
                startActivity<LoginActivity>()
            }
            .show()
    }

    private fun setRemoveNovelButton() {
        binding.bFNovelInfoContentBookshelf.setIconResource(R.drawable.ic_baseline_favorite)
        binding.bFNovelInfoContentBookshelf.text = getString(R.string.added_in_bookshelf)
    }

    private fun setLocalFavoriteButton(isFavorite: Boolean) {
        if (isFavorite) {
            binding.bFNovelInfoContentBookshelf.setIconResource(R.drawable.ic_baseline_favorite)
            binding.bFNovelInfoContentBookshelf.text = getString(R.string.added_in_local_library)
        } else {
            binding.bFNovelInfoContentBookshelf.setIconResource(R.drawable.ic_outline_favorite)
            binding.bFNovelInfoContentBookshelf.text = getString(R.string.add_to_local_library)
        }
    }

    private fun setAddNovelButton() {
        binding.bFNovelInfoContentBookshelf.setIconResource(R.drawable.ic_outline_favorite)
        binding.bFNovelInfoContentBookshelf.text = getString(R.string.add_to_bookshelf)
    }
}
