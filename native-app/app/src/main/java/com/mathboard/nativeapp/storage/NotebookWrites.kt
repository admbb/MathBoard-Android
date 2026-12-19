package com.mathboard.nativeapp.storage

import android.os.Handler
import android.os.Looper
import com.mathboard.nativeapp.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Schedule on the UI thread. The worker never traverses the live canvas. */
internal class NotebookWrites(
    private val save: (NotebookDoc)->Unit,
    private val remove: (String)->Unit,
    private val list: ()->List<BookSummary>,
    private val schedule: (Runnable, Long)->Unit,
    private val cancel: (Runnable)->Unit,
    private val error: (String)->Unit
) {
    constructor(repository:NotebookRepository, main:Handler = Handler(Looper.getMainLooper()), error:(String)->Unit) :
        this(repository::saveFrozen,repository::delete,repository::summaries,
            { task,ms -> main.postDelayed(task,ms) },{ main.removeCallbacks(it) },error)

    private val dirty = mutableMapOf<String, Runnable>()
    private val latest = ConcurrentHashMap<String, NotebookDoc>()
    private val deleted = ConcurrentHashMap.newKeySet<String>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    private val generations = mutableMapOf<String, Long>()
    private val revision = AtomicLong()
    private class DiskQueue {
        companion object {
            // The replacement Activity must not overtake work still draining after a timeout.
            @Volatile private var draining: Job? = null
        }
        private var previous = draining
        private val tasks = Channel<() -> Unit>(Channel.UNLIMITED)
        private val worker = CoroutineScope(Dispatchers.IO).launch {
            previous?.join()
            previous = null
            for (task in tasks) task()
        }

        fun close() {
            draining = worker
            tasks.close()
        }

        fun enqueue(task: () -> Unit) {
            check(worker.isActive)
            tasks.trySend(task).getOrThrow()
        }
    }

    private val diskQueue = DiskQueue()
    private var tail: CompletableDeferred<Unit>? = null

    // Only explicit single-page edits may reuse a previously detached page.
    private var source: NotebookDoc? = null
    private var baseline: NotebookDoc? = null
    private val changedPages = mutableSetOf<String>()
    private val appendOnlyPages = mutableSetOf<String>()

    fun requestPage(doc:NotebookDoc, page:NotePage, appended: Boolean = false) {
        if (source === doc) {
            if (page.id !in changedPages && appended) appendOnlyPages.add(page.id)
            if (!appended) appendOnlyPages.remove(page.id)
            changedPages.add(page.id)
        }
        queue(doc)
    }

    fun pending(id: String) = latest[id]
    suspend fun summaries(): List<BookSummary> {
        val disk = withContext(Dispatchers.IO) { list() }
        return withContext(Dispatchers.Main) {
            (latest.values.map { it.summary() } + disk).filterNot { it.id in deleted }
                .distinctBy { it.id }.sortedByDescending { it.updated }
        }
    }
    fun version() = revision.get()

    private fun post(action: () -> Unit) = schedule(Runnable(action), 0L)

    private fun submit(work: ()->Unit) {
        val done = CompletableDeferred<Unit>()
        tail = done
        diskQueue.enqueue {
            try { work() } catch (e: Exception) {
                post { error(e.message ?: "笔记保存失败") }
            } finally {
                done.complete(Unit)
            }
        }
    }

    fun request(doc: NotebookDoc) {
        if (source === doc) { baseline = null; appendOnlyPages.clear() }
        queue(doc)
    }

    private fun queue(doc: NotebookDoc) {
        if (doc.id in deleted) return
        val version = revision.incrementAndGet()
        generations[doc.id] = version
        doc.updatedAt = System.currentTimeMillis()
        latest[doc.id] = doc
        dirty.remove(doc.id)?.let { cancel(it) }
        val task = Runnable {
            dirty.remove(doc.id)
            val old = baseline?.takeIf { source === doc }?.pages?.associateBy { it.id }
            val frozen = doc.copy(pages = doc.pages.mapTo(mutableListOf()) { page ->
                val previous = old?.get(page.id)
                when {
                    previous == null -> snapshotPage(page)
                    page.id !in changedPages -> previous
                    page.id in appendOnlyPages && page.strokes.size >= previous.strokes.size -> {
                        val strokes = previous.strokes.toMutableList()
                        for (i in previous.strokes.size until page.strokes.size) {
                            val stroke = page.strokes[i]
                            strokes.add(stroke.copy(points = stroke.points.toMutableList()))
                        }
                        previous.copy(strokes = strokes)
                    }
                    else -> snapshotPage(page)
                }
            })
            source = doc
            baseline = frozen
            changedPages.clear()
            appendOnlyPages.clear()
            submit {
                try {
                    save(frozen)
                    failed.remove(doc.id)
                    post {
                        if (generations[doc.id] == version) {
                            latest.remove(doc.id)
                            generations.remove(doc.id)
                        }
                    }
                } catch (e: Exception) {
                    failed.add(doc.id)
                    throw e
                }
            }
        }
        dirty[doc.id] = task
        schedule(task,800)
    }

    fun delete(id: String) {
        if (source?.id == id) { source = null; baseline = null; changedPages.clear(); appendOnlyPages.clear() }
        generations.remove(id)
        deleted.add(id)
        dirty.remove(id)?.let { cancel(it) }
        latest.remove(id)
        failed.remove(id)
        submit { remove(id) }
    }

    // A closed channel still drains buffered saves. Do not wait twice after an onStop timeout.
    fun close() {
        if (dirty.isNotEmpty() || failed.isNotEmpty()) flush()
        diskQueue.close()
    }

    fun retryFailed() {
        failed.toList().forEach { id -> if (id !in dirty) latest[id]?.let(::request) }
    }

    /** True means the queue drained, including attempts that reported a save error.
     * Timing out never cancels an in-flight disk operation. */
    fun flush(timeoutMillis: Long = 3_000L): Boolean {
        retryFailed()
        dirty.values.toList().forEach { cancel(it); it.run() }
        val last = tail ?: return true
        if (last.isCompleted) return true
        return runBlocking { withTimeoutOrNull(timeoutMillis) { last.await() } != null }
    }
}
