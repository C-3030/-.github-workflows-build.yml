package com.perol.asdpl.pixivez.ui.novel

import android.os.Bundle
import android.view.View
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.perol.asdpl.pixivez.R
import androidx.lifecycle.lifecycleScope
import com.perol.asdpl.pixivez.base.BaseVBFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.databinding.FragmentNovelListBinding
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.objects.argument
import com.perol.asdpl.pixivez.objects.argumentNullable
import com.perol.asdpl.pixivez.services.Event
import com.perol.asdpl.pixivez.services.FlowEventBus
import kotlinx.coroutines.launch

// 泛化小说列表:按 NOVEL_TAG 选数据源,next_url 上拉分页。
// Follow / UserBookmark 顶部提供 公开/非公开 切换。
class NovelListFragment : BaseVBFragment<FragmentNovelListBinding>() {
    private var novelTag: String by argument(NOVEL_TAG.UserNovels.name)
    private var extraArgs: MutableMap<String, Any?>? by argumentNullable()
    private lateinit var novelListAdapter: NovelListAdapter
    private val viewModel: NovelListViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.setup(NOVEL_TAG.valueOf(novelTag), extraArgs)
    }

    override fun loadData() {
        viewModel.onLoadFirst()
    }

    override fun onResume() {
        isLoaded = novelListAdapter.data.isNotEmpty()
        super.onResume()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        novelListAdapter = NovelListAdapter(R.layout.view_novel_item)
        initViewModel()
        binding.recyclerview.apply {
            adapter = novelListAdapter
            layoutManager = LinearLayoutManager(requireContext())
        }
        novelListAdapter.setOnLoadMoreListener { viewModel.onLoadMore() }
        binding.swipeRefreshLayout.setOnRefreshListener { viewModel.onLoadFirst() }
        configRating()
        configRestrict()
        // 搜索页改筛选(包含/排除标签)后,本页要跟着重新搜
        if (viewModel.tag == NOVEL_TAG.Search) {
            lifecycleScope.launch {
                FlowEventBus.observe<Event.SearchFilterChanged>(viewLifecycleOwner) {
                    viewModel.onLoadFirst()
                }
            }
        }
    }

    /** 排行页的子 tab 本身已经按 SFW / R18 / R18G 分好,不用再叠一层 */
    private val isRankPage: Boolean
        get() = viewModel.tag == NOVEL_TAG.Rank

    // 分级筛选:全年龄 / R18 / R18G(可多选,至少一个),和插画页共用同一个设置
    private fun configRating() {
        if (isRankPage || viewModel.tag == NOVEL_TAG.Search) {
            // 排行子 tab 本来就按分级分好了;搜索页另有标签筛选
            binding.btnRating.visibility = View.GONE
            return
        }
        binding.btnRating.text = com.perol.asdpl.pixivez.data.ContentRating.label()
        binding.btnRating.setOnClickListener {
            val labels = arrayOf(
                getString(R.string.rating_all),
                getString(R.string.rating_r18),
                getString(R.string.rating_r18g)
            )
            val checked = booleanArrayOf(
                com.perol.asdpl.pixivez.data.ContentRating.isOn(0),
                com.perol.asdpl.pixivez.data.ContentRating.isOn(1),
                com.perol.asdpl.pixivez.data.ContentRating.isOn(2)
            )
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.rating_filter)
                .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
                .setPositiveButton(R.string.ok) { _, _ ->
                    if (checked.none { it }) {
                        Toasty.warning(requireContext(), R.string.rating_keep_one)
                        return@setPositiveButton
                    }
                    var mask = 0
                    checked.forEachIndexed { level, on -> if (on) mask = mask or (1 shl level) }
                    if (mask == com.perol.asdpl.pixivez.data.ContentRating.mask) {
                        return@setPositiveButton
                    }
                    com.perol.asdpl.pixivez.data.ContentRating.mask = mask
                    binding.btnRating.text = com.perol.asdpl.pixivez.data.ContentRating.label()
                    // 重新拉一页,免得被筛掉的条目在列表里留空
                    novelListAdapter.setList(mutableListOf())
                    viewModel.onLoadFirst()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    /** 只留下当前选中的分级(全年龄 / R18 / R18G);排行页不筛 */
    private fun visible(list: List<com.perol.asdpl.pixivez.data.model.Novel>) =
        if (isRankPage) list.toMutableList()
        else list.filter { com.perol.asdpl.pixivez.data.ContentRating.matches(it.x_restrict) }
            .toMutableList()

    // 仅 Follow / UserBookmark 显示公开/非公开切换,照插画动态页的做法
    private fun configRestrict() {
        val toggleable =
            viewModel.tag == NOVEL_TAG.Follow || viewModel.tag == NOVEL_TAG.UserBookmark
        if (!toggleable) {
            binding.btnRestrict.visibility = View.GONE
            return
        }
        binding.btnRestrict.visibility = View.VISIBLE
        renderRestrict()
        val items = arrayOf(getString(R.string.publics), getString(R.string.privates))
        binding.btnRestrict.setOnClickListener {
            MaterialDialogs(requireContext()).show {
                setSingleChoiceItems(
                    items,
                    if (viewModel.restrict.value == "public") 0 else 1
                ) { _, index ->
                    viewModel.restrict.value = if (index == 0) "public" else "private"
                    renderRestrict()
                    viewModel.onLoadFirst()
                }
            }
        }
    }

    private fun renderRestrict() {
        binding.btnRestrict.setText(
            if (viewModel.restrict.value == "public") R.string.publics else R.string.privates
        )
    }

    private fun initViewModel() {
        viewModel.data.observe(viewLifecycleOwner) {
            if (it != null) novelListAdapter.setList(visible(it)) else novelListAdapter.loadMoreFail()
        }
        viewModel.nextUrl.observe(viewLifecycleOwner) {
            if (it != null) novelListAdapter.loadMoreComplete() else novelListAdapter.loadMoreEnd()
        }
        viewModel.dataAdded.observe(viewLifecycleOwner) {
            if (it == null) {
                novelListAdapter.loadMoreFail()
                return@observe
            }
            val more = visible(it)
            if (more.isEmpty()) novelListAdapter.loadMoreComplete()
            else novelListAdapter.addData(more)
        }
        viewModel.isRefreshing.observe(viewLifecycleOwner) {
            binding.swipeRefreshLayout.isRefreshing = it
        }
    }

    companion object {
        fun newInstance(
            tag: NOVEL_TAG,
            extraArgs: MutableMap<String, Any?>? = null
        ) = NovelListFragment().apply {
            this.novelTag = tag.name
            this.extraArgs = extraArgs
        }
    }
}
