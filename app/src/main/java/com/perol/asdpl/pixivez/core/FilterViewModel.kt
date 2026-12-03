/*
 * MIT License
 *
 * Copyright (c) 2022 ultranity
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.core

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.Checkable
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.customview.customView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.DMutableLiveData
import com.perol.asdpl.pixivez.base.KotlinUtil.asMutableList
import com.perol.asdpl.pixivez.base.KotlinUtil.plus
import com.perol.asdpl.pixivez.base.KotlinUtil.times
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.base.checkUpdate
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.DialogPicListFilterBinding
import com.perol.asdpl.pixivez.objects.FileUtil
import com.perol.asdpl.pixivez.objects.KVData
import com.perol.asdpl.pixivez.services.PxEZApp
import kotlin.reflect.KMutableProperty0

enum class ADAPTER_TYPE {
    PIC_LIKE,
    PIC_USER_LIKE,
    PIC_BTN,
    PIC_USER_BTN,
}

//PicListFilterKV(TAG)

open class PicListFilterKV(tag: String) : KVData(tag) {
    init {
        kv.disableAutoCommit()
    }

    fun applyConfig() {
        kv.commit()
    }

    var adapterType by int("adapter_type", -1)
    var localSanity by int("max_sanity", 7)
    val maxSanity: Int
        get() = localSanity.coerceAtMost(PxEZApp.restrictSanity)
    var minLike by int("minLike", 0)
    var minViewed by int("minViewed", 0)
    var minLikeRate by int("minLikeRate", 0)

    var showBlocked by boolean("showBlocked", false)

    var showBookmarked by boolean("showBookmarked", true)
    var showNotBookmarked by boolean("showNotBookmarked", true)
    var showDownloaded by boolean("showDownloaded", true)
    var showNotDownloaded by boolean("showNotDownloaded", true)

    var showIllust by boolean("showIllust", true)
    var showManga by boolean("showManga", true)
    var showUgoira by boolean("showUgoira", true)

    var showFollowed by boolean("showFollowed", true)
    var showNotFollowed by boolean("showNotFollowed", true)

    var showAINone by boolean("showAINone", true)
    var showAIHalf by boolean("showAIHalf", true)
    var showAIFull by boolean("showAIFull", true)

    var showPrivate by boolean("showPrivate", true)
    var showPublic by boolean("showPublic", true)

    var startTime by long("startTime", 0)
    var endTime by long("endTime", Long.MAX_VALUE)

    var sortTime by boolean("sortTime", false)
    var sortLike by boolean("sortLike", false)
    var sortView by boolean("sortView", false)
}

fun xorCondition(showTrue: Boolean, showFalse: Boolean, bool: Boolean): Boolean {
    //(!showBookmarked && item.is_bookmarked) || (!showNotBookmarked && !item.is_bookmarked)
    return (!(showTrue and showFalse)) && (showTrue xor bool)
}

class PicsFilter(tag: String) : PicListFilterKV(tag) {
    var blockTags: Set<String>? = null
    var blockUsers: Set<Int>? = null
    /** 首页(推荐)本来就不会推 R18/R18G,别在那里做分级过滤 */
    var ratingFilterEnabled = true
    fun needHide(item: Illust, checkBlock: Boolean = false, checkSanity: Boolean = true): Boolean =
        // 分级:全年龄 / R18 / R18G 多选,没勾上的隐藏
        (ratingFilterEnabled && !com.perol.asdpl.pixivez.data.ContentRating.matches(item.x_restrict)) ||
                (checkBlock && needBlock(item)) || (checkSanity && blockSanity(item)) ||
                xorCondition(showPrivate, showPublic, item.restricted) ||
                xorCondition(showBookmarked, showNotBookmarked, item.is_bookmarked) ||
                xorCondition(showFollowed, showNotFollowed, item.user.is_followed) ||
                xorCondition(showDownloaded, showNotDownloaded, FileUtil.isDownloaded(item)) ||
                (!showAINone && item.illust_ai_type == 0) || (!showAIHalf && item.illust_ai_type == 1) || (!showAIFull && item.illust_ai_type == 2) ||
                (!showIllust && (item.type == "illust")) || (!showManga && (item.type == "manga")) || (!showUgoira && (item.type == "ugoira"))
    //|| (minLike > item.total_bookmarks) || (minViewed > item.total_view) || (minLikeRate*item.total_view> item.total_bookmarks)

    fun needBlock(item: Illust): Boolean {
        if (blockTags.isNullOrEmpty()) {
            if (blockUsers.isNullOrEmpty()) {
                return false
            }
        } else {
            if (item.tags.map { it.name }
                    .any { blockTags!!.contains(it) }) {
                return true
            }
        }
        return blockUsers?.contains(item.user.id) == true
    }

    fun blockSanity(item: Illust): Boolean {
        return item.sanity > maxSanity
        //return ((maxSanity != 7) && ((item.x_restrict + item.sanity_level) > maxSanity))
    }
}

class FilterViewModel : ViewModel() {
    var TAG = "FilterViewModel"
    var spanNum = 2
    lateinit var filter: PicsFilter
    var adapterType = DMutableLiveData(ADAPTER_TYPE.PIC_USER_LIKE)
    var modeCollect = false
    fun init(tag: String) {
        TAG = tag
        filter = PicsFilter(TAG)
        filter.ratingFilterEnabled = TAG_TYPE.check(TAG) != TAG_TYPE.Recommend
        if (!PxEZApp.instance.pre.getBoolean("r18on", false))
            filter.showPrivate = false
        if (filter.adapterType >= 0)
            adapterType.overrideValue(ADAPTER_TYPE.entries[filter.adapterType])
        else if (TAG_TYPE.isUserContent(TAG))
            adapterType.overrideValue(ADAPTER_TYPE.PIC_LIKE)
    }

    fun applyConfig() = filter.applyConfig()
    fun getAdapter() = if (modeCollect) {
        DownPicListAdapter(filter)
    } else when (adapterType.value) {
        ADAPTER_TYPE.PIC_BTN -> PicListBtnAdapter(filter)
        ADAPTER_TYPE.PIC_USER_BTN -> PicListBtnUserAdapter(filter)
        ADAPTER_TYPE.PIC_LIKE -> PicListXAdapter(filter)
        ADAPTER_TYPE.PIC_USER_LIKE -> PicListXUserAdapter(filter)
    }
}

fun showFilterDialog(
    context: Context,
    picListFragment: PicListFragment,
    filterModel: FilterViewModel,
    layoutInflater: LayoutInflater,
    layoutManager: StaggeredGridLayoutManager
): MaterialDialog {
    val propsMap = hashSetOf<Pair<Checkable, KMutableProperty0<Boolean>>>()
    fun pairBtnFilter(view: Checkable, props: KMutableProperty0<Boolean>) {
        propsMap.add(view to props)
        view.isChecked = props.get()
    }

    val dialog = DialogPicListFilterBinding.inflate(layoutInflater)
    // 分级三选一(全年龄 / R18 / R18G):按钮 id 按 0/1/2 排
    val ratingButtons = intArrayOf(
        R.id.show_rating_all, R.id.show_rating_r18, R.id.show_rating_r18g
    )
    val ratingBefore = com.perol.asdpl.pixivez.data.ContentRating.mask
    val filter = filterModel.filter
    dialog.apply {
        if (!PxEZApp.instance.pre.getBoolean("init_download_filter", false))
            toggleDownload.setOnClickListener {
                showFilterDownloadDialog(context)
            }
        if (PxEZApp.instance.pre.getBoolean("r18on", false)) {
            dialog.toggleRestrict.visibility = View.VISIBLE
        }
        sliderSanity.valueTo = PxEZApp.restrictSanity.toFloat()
        sliderSanity.value = filter.maxSanity.toFloat()
        sliderSpan.value = layoutManager.spanCount.toFloat()
        //filterModel.spanNum.value!!.toFloat()
        pairBtnFilter(showBlocked, filter::showBlocked)

        pairBtnFilter(showBookmarked, filter::showBookmarked)
        pairBtnFilter(showNotBookmarked, filter::showNotBookmarked)

        pairBtnFilter(showDownloaded, filter::showDownloaded)
        pairBtnFilter(showNotDownloaded, filter::showNotDownloaded)

        pairBtnFilter(showFollowed, filter::showFollowed)
        pairBtnFilter(showNotFollowed, filter::showNotFollowed)

        pairBtnFilter(showIllust, filter::showIllust)
        pairBtnFilter(showManga, filter::showManga)
        pairBtnFilter(showUgoira, filter::showUgoira)

        pairBtnFilter(showAINone, filter::showAINone)
        pairBtnFilter(showAIHalf, filter::showAIHalf)
        pairBtnFilter(showAIFull, filter::showAIFull)

        pairBtnFilter(showPrivate, filter::showPrivate)
        pairBtnFilter(showPublic, filter::showPublic)

        // 分级可以多选:把当前勾上的都点亮;首页(推荐)不显示这一行
        toggleRating.visibility =
            if (filter.ratingFilterEnabled) View.VISIBLE else View.GONE
        ratingButtons.forEachIndexed { level, id ->
            if (com.perol.asdpl.pixivez.data.ContentRating.isOn(level)) toggleRating.check(id)
            else toggleRating.uncheck(id)
        }
        listOf(
            hideUserImg,
            showUserImg
        )[filterModel.adapterType.value.ordinal % 2].isChecked = true
        listOf(
            hideSaveBtn,
            showSaveBtn
        )[filterModel.adapterType.value.ordinal / 2].isChecked = true
    }
    return MaterialDialog(context).show {
        customView(view = dialog.root, scrollable = true)
        positiveButton {
            var changed = false
            propsMap.forEach {
                if (it.first.isChecked != it.second.get()) {
                    it.second.set(it.first.isChecked)
                    changed = true
                }
            }
            if (filterModel.filter.localSanity != dialog.sliderSanity.value.toInt())
                changed = true
            filterModel.filter.localSanity = dialog.sliderSanity.value.toInt()
            val adapterVersion =
                ADAPTER_TYPE.entries[dialog.showSaveBtn.isChecked * 2 + dialog.showUserImg.isChecked]
            val span = dialog.sliderSpan.value.toInt()
            layoutManager.spanCount = if (span == 0) filterModel.spanNum else span
            if (filterModel.adapterType.checkUpdate(adapterVersion)) {
                val data = picListFragment.picListAdapter.mData
                picListFragment.configAdapter()
                picListFragment.picListAdapter.initData(data)
                //Note: keep default behavior if not specified
                filterModel.filter.adapterType = adapterVersion.ordinal
            }
            if (filter.ratingFilterEnabled) {
                val checked = dialog.toggleRating.checkedButtonIds
                var ratingNow = 0
                ratingButtons.forEachIndexed { level, id ->
                    if (id in checked) ratingNow = ratingNow or (1 shl level)
                }
                if (ratingNow != 0 && ratingNow != ratingBefore) {
                    com.perol.asdpl.pixivez.data.ContentRating.mask = ratingNow
                    changed = true
                }
            }
            if (changed) {
                picListFragment.picListAdapter.resetFilterFlag()
            }
            filterModel.applyConfig()
        }
        negativeButton(R.string.sort_by) {
            MaterialDialogs(context).show {
                setItems(
                    arrayOf(
                        context.getString(R.string.illustid),
                        context.getString(R.string.bookmark),
                        context.getString(R.string.view),
                        context.getString(R.string.view_comment),
                        context.getString(R.string.create_time)
                    )
                ) { _, index ->
                    val sorted = when (index) { //in-place sort
                        0 -> picListFragment.picListAdapter.data.sortedBy { it.id }
                        1 -> picListFragment.picListAdapter.data.sortedBy { it.total_bookmarks }
                        2 -> picListFragment.picListAdapter.data.sortedBy { it.total_view }
                        3 -> picListFragment.picListAdapter.data.sortedBy { it.total_comments }
                        4 -> picListFragment.picListAdapter.data.sortedBy { it.create_date }
                        else -> null
                    }

                    if (sorted != null)
                        picListFragment.picListAdapter.setDiffNewData(sorted.asMutableList())
                }
            }
        }
    }
}

fun showFilterDownloadDialog(context: Context) = MaterialDialog(context).show {
    PxEZApp.instance.pre.edit {
        putBoolean("init_download_filter", true)
    }
    title(R.string.hide_downloaded)
    message(R.string.hide_downloaded_detail) {
        html()
    }
    positiveButton(R.string.I_know) { }
    neutralButton(R.string.download) {
        val uri = context.getString(R.string.plink).toUri()
        val intent = Intent(Intent.ACTION_VIEW, uri)
        context.startActivity(intent)
    }
}