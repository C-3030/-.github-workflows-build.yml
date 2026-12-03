package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.services.PxEZApp
import java.io.File

/**
 * 小说封面缓存。以前封面直接写在导出目录(/sdcard/PxEz/Novel)里，
 * 相册会把它们当照片全扫出来，所以改放应用私有 cache 目录:
 * 系统媒体库读不到，卸载/清缓存时自动清掉。
 */
object NovelCoverCache {
    private fun dir(): File = File(PxEZApp.instance.cacheDir, "novel_covers").apply { mkdirs() }

    /** 以导出文件名做 key，同一个作品重复导出会复用同一张 */
    fun fileFor(exported: File): File = File(dir(), exported.name + ".cover")

    fun find(exported: File): File? = fileFor(exported).takeIf { it.exists() && it.length() > 0 }

    fun save(exported: File, bytes: ByteArray): File? = try {
        val target = fileFor(exported)
        target.writeBytes(bytes)
        target
    } catch (e: Exception) {
        null
    }
}
