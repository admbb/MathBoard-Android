package com.mathboard.nativeapp.collab

import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Test

class CollabTest {
    @Test fun oldDocument() {
        val d=wire.decodeFromString<NotebookDoc>("""{"pages":[{"texts":[{"x":2,"y":3,"text":"old"}]}]}""")
        val p=d.currentPage()
        assertEquals(0L,p.version)
        assertFalse(p.texts.single().isDeleted)
        assertEquals(0,p.texts.single().versionNonce)
    }
    @Test fun convergence() {
        fun v(n:Long,r:Int,del:Boolean=false)=Change("page","texts",
            TextCard("same",1f,1f,"v$n",version=n,versionNonce=r,isDeleted=del))
        val events=listOf(v(0,2),v(1,4),v(2,2),v(2,3,true),v(1,9))
        repeat(100) {
            val m=CollabReconciler()
            events.shuffled().forEach { m.merge(it) }
            assertTrue(m.missing(emptyMap()).single().value.isDeleted)
            assertTrue(m.missing(m.vector()).isEmpty())
            assertFalse(m.merge(v(2,3)))
        }
    }
    @Test fun partitionAndUndo() {
        val a=CollabReconciler()
        val b=CollabReconciler()
        fun write(m:CollabReconciler):NotePage {
            val p=NotePage("shared")
            repeat(10) {
                p.strokes.add(InkStroke(tool=ToolType.PEN,color=-1,width=2f))
                assertEquals(1,m.appended(p).size)
            }
            return p
        }
        val p=write(a)
        val q=write(b)
        val left=a.missing(b.vector())
        val right=b.missing(a.vector())
        assertEquals(10,left.size)
        fun deliver(m:CollabReconciler,page:NotePage,changes:List<Change>) {
            changes.forEach { if(m.merge(it)) Change.decode(it.encode()).applyTo(page) }
            assertTrue(m.local(page).isEmpty())
        }
        deliver(a,p,right);deliver(b,q,left)
        assertEquals(a.vector(),b.vector())
        val removed=p.strokes.removeAt(0)
        val delete=a.local(p)
        deliver(b,q,delete)
        assertEquals(19,q.strokes.size)
        p.strokes.add(removed)
        deliver(b,q,a.local(p))
        assertEquals(20,q.strokes.size)
        assertFalse(b.merge(delete.single()))
    }
    @Test fun encryptionAndTamper() {
        val key=newKey()
        val a=RoomCipher(key);val b=RoomCipher(key)
        val raw="课堂".toByteArray()
        val data=a.transform(raw,true,"123456:blob")
        assertArrayEquals(raw,b.transform(data,false,"123456:blob"))
        assertTrue(runCatching {b.transform(data,false,"123456:presence")}.isFailure)
        data[0]=(data[0].toInt() xor 1).toByte()
        assertTrue(runCatching {b.transform(data,false,"123456:blob")}.isFailure)
    }
}
