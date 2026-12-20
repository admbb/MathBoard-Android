package com.mathboard.nativeapp.canvas

import androidx.collection.LruCache
import androidx.ink.strokes.Stroke
import com.mathboard.nativeapp.model.NotebookDoc
import java.util.IdentityHashMap

/** Identity is intentional. NotebookDoc is mutable and its structural hash walks every page. */
class InkMeshStore internal constructor() {
    internal class Entry(val signature: Long, val mesh: Stroke, val kb: Int)
    internal val cache = object : LruCache<String, Entry>(JetpackInkMeshCache.budgetKb) {
        override fun sizeOf(key: String, value: Entry) = value.kb
    }
    @Volatile internal var epoch = 0L
    @Volatile internal var closed = false
    private var panes = 0

    @Synchronized fun clear() {
        epoch++
        cache.evictAll()
    }

    @Synchronized internal fun evict(id: String) {
        epoch++
        cache.remove(id)
    }

    companion object {
        private val open = IdentityHashMap<NotebookDoc, InkMeshStore>()

        @Synchronized fun acquire(doc: NotebookDoc): InkMeshStore =
            open.getOrPut(doc) { InkMeshStore() }.also { it.panes++ }

        @Synchronized fun release(doc: NotebookDoc, store: InkMeshStore) {
            check(open[doc] === store)
            if (--store.panes == 0) {
                open.remove(doc)
                store.closed = true
                store.clear()
            }
        }

        @Synchronized fun trim() {
            open.values.forEach { it.clear() }
            JetpackInkMeshCache.clear()
        }
    }
}
