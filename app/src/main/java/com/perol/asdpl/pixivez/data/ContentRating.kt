package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.services.PxEZApp

/**
 * 内容分级筛选:全年龄 / R18 / R18G,可以同时选一个、两个或三个,但不能一个都不选。
 * 插画和小说共用同一份设置;默认:开了 R18 的用户三个全开,否则只开全年龄。
 */
object ContentRating {
    const val ALL = 0
    const val R18 = 1
    const val R18G = 2

    private const val KEY = "content_rating_mask"
    private const val ALL_BITS = 0b111

    private fun defaultMask(): Int =
        if (PxEZApp.instance.pre.getBoolean("r18on", false)) ALL_BITS else 0b001

    var mask: Int
        get() {
            val pre = PxEZApp.instance.pre
            val m = if (!pre.contains(KEY)) defaultMask() else pre.getInt(KEY, defaultMask()) and ALL_BITS
            return if (m == 0) defaultMask() else m
        }
        set(value) {
            val m = value and ALL_BITS
            // 至少保留一个
            if (m == 0) return
            PxEZApp.instance.pre.edit().putInt(KEY, m).apply()
        }

    private fun bit(level: Int): Int = 1 shl level.coerceIn(ALL, R18G)

    fun isOn(level: Int): Boolean = mask and bit(level) != 0

    fun setOn(level: Int, on: Boolean) {
        mask = if (on) mask or bit(level) else mask and bit(level).inv()
    }

    fun levelOf(selected: List<Int>): Int {
        var m = 0
        selected.forEach { m = m or bit(it) }
        return m
    }

    fun matches(xRestrict: Int): Boolean = isOn(xRestrict.coerceIn(ALL, R18G))

    /** 当前选中的分级文字,比如 "全年龄/R18" */
    fun label(): String = listOf(ALL, R18, R18G)
        .filter { isOn(it) }
        .joinToString("/") { if (it == ALL) "全年龄" else if (it == R18) "R18" else "R18G" }
}
