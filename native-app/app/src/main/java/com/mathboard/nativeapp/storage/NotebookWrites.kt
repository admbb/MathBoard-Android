package com.mathboard.nativeapp.storage

import android.os.Handler
import android.os.Looper
import com.mathboard.nativeapp.model.*
import kotlinx.coroutines.*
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
        this(repository::save,repository::delete,repository::summaries,
            { task,ms -> main.postDelayed(task,ms) },{ main.removeCallbacks(it) },error)

    private val dirty = mutableMapOf<String, Runnable>()
    private val latest = ConcurrentHashMap<String, NotebookDoc>()
    private val deleted = ConcurrentHashMap.newKeySet<String>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    private val revision = AtomicLong()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tail: Job? = null

    fun beginSession(repository: NotebookRepository, id: String) {
        submit { repository.beginSession(id) }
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
        val previous = tail
        tail = scope.launch {
            previous?.join()
            try { work() } catch (e: Exception) {
                post { error(e.message ?: "笔记保存失败") }
            }
        }
    }

    fun request(doc: NotebookDoc) {
        if (doc.id in deleted) return
        revision.incrementAndGet()
        doc.updatedAt = System.currentTimeMillis()
        latest[doc.id] = doc
        dirty.remove(doc.id)?.let { cancel(it) }
        val task = Runnable {
            dirty.remove(doc.id)
            val frozen = doc.snapshot()
            submit {
                try {
                    save(frozen)
                    failed.remove(doc.id)
                    post {
                        if (latest[doc.id] === doc && doc.updatedAt == frozen.updatedAt && !dirty.containsKey(doc.id))
                            latest.remove(doc.id)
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
        deleted.add(id)
        dirty.remove(id)?.let { cancel(it) }
        latest.remove(id)
        failed.remove(id)
        submit { remove(id) }
    }

    fun flush() {
        failed.toList().forEach { id -> if (id !in dirty) latest[id]?.let(::request) }
        dirty.values.toList().forEach { cancel(it); it.run() }
        val last = tail
        if (last != null) runBlocking { last.join() }
    }
}
