package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.services.PxEZApp

/**
 * 内容分级筛选:全年龄 / R18 / R18G,三选一。
 * 插画和小说共用同一个设置(存在 prefs 里),两边切来切去不用重复设。
 */
object ContentRating {
    const val ALL = 0
    const val R18 = 1
    const val R18G = 2

    private const val KEY = "content_rating_level"

    var level: Int
        get() {
            val pre = PxEZApp.instance.pre
            // 没设置过时的默认值:开了 R18 的用户默认看 R18,否则全年龄
            if (!pre.contains(KEY)) return if (pre.getBoolean("r18on", false)) R18 else ALL
            return pre.getInt(KEY, ALL).coerceIn(ALL, R18G)
        }
        set(value) {
            PxEZApp.instance.pre.edit().putInt(KEY, value.coerceIn(ALL, R18G)).apply()
        }

    fun label(level: Int = this.level): String = when (level) {
        R18 -> "R18"
        R18G -> "R18G"
        else -> "全年龄"
    }

    /** 作品(插画的 x_restrict / 小说的 x_restrict)是否属于当前选中的分级 */
    fun matches(xRestrict: Int): Boolean = xRestrict.coerceIn(ALL, R18G) == level
}
