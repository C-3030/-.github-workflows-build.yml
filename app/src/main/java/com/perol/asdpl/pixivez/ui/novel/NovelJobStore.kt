package com.perol.asdpl.pixivez.ui.novel

import android.content.Context
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.model.Novel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 小说导出的后台队列。批量导出/重新下载都走这里,
 * 下载页(DownloadManagerActivity)把这个队列渲染成带进度的行,跟插画一样能看进度。
 */
object NovelJobStore {
    enum class State { RUNNING, DONE, FAILED }

    class Job(
        val key: String,
        val novelId: Int,
        val title: String,
        val formats: List<NovelExporter.Format>,
    ) {
        @Volatile
        var state: State = State.RUNNING

        @Volatile
        var progress: Int = 0

        @Volatile
        var detail: String = ""
    }

    private val jobs = LinkedHashMap<String, Job>()
    private val lock = Any()

    fun snapshot(): List<Job> = synchronized(lock) { jobs.values.toList() }

    fun hasRunning(): Boolean = synchronized(lock) { jobs.values.any { it.state == State.RUNNING } }

    fun clearFinished() = synchronized(lock) {
        jobs.entries.removeAll { it.value.state != State.RUNNING }
    }

    /**
     * 逐本导出。[formatsOf] 决定这本要导出/重下哪几种格式。
     * overwrite = true 覆盖同名文件;false 已存在就跳过。
     */
    fun start(
        context: Context,
        novels: List<Novel>,
        formatsOf: (Novel) -> List<NovelExporter.Format>,
        overwrite: Boolean,
    ) {
        if (novels.isEmpty()) return
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val repo = RetrofitRepository.getInstance()
            for (novel in novels) {
                val formats = formatsOf(novel)
                if (formats.isEmpty()) continue
                val key = novel.id.toString() + "_" + formats.joinToString("") { it.ext }
                val job = Job(key, novel.id, novel.title, formats)
                synchronized(lock) { jobs[key] = job }
                try {
                    val html = repo.api.getNovelText(novel.id).use { it.string() }
                    val web = parseWebNovel(html) ?: error("正文解析失败")
                    val chunks = chunkNovel(
                        web.text,
                        resolvePixiv = { pid ->
                            web.illusts?.get(pid.toString())?.illust?.images
                                ?.let { it.medium ?: it.original }
                        },
                        resolveUploaded = { iid ->
                            web.images?.get(iid)?.urls?.let { it.mw480 ?: it.original }
                        },
                    )
                    job.progress = 60
                    formats.forEach { format ->
                        NovelExporter.export(
                            appContext,
                            novel,
                            chunks,
                            format,
                            if (overwrite) NovelExporter.ConflictMode.OVERWRITE
                            else NovelExporter.ConflictMode.SKIP
                        )
                    }
                    job.progress = 100
                    job.state = State.DONE
                } catch (e: Exception) {
                    job.detail = e.message ?: ""
                    job.state = State.FAILED
                }
            }
        }
    }
}
