package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.*
import org.junit.Assert.*
import org.junit.Test

class RichNoteCardRendererTest {
    @Test fun parsesTeachingBlocksAndBadInput() {
        val blocks=RichMarkdown.blocks("# 题目\n## 解答\n### 计算\n- **变形** \$x^2\$\n1. 作答\n> 提示\n\$\$\\frac{a}{b}\$\$\n孤立 \$\n\u0060\u0060\u0060kotlin\nval a=1\n\u0060\u0060\u0060")
        assertEquals(listOf(1,2,3),blocks.take(3).map { it.level })
        assertEquals("•",blocks[3].prefix)
        assertEquals("1.",blocks[4].prefix)
        assertEquals(RichMarkdown.Kind.QUOTE,blocks[5].kind)
        assertEquals(RichMarkdown.Kind.DISPLAY,blocks[6].kind)
        assertEquals("\\frac{a}{b}",blocks[6].text)
        assertEquals("孤立 $",blocks[7].text)
        assertEquals(RichMarkdown.Kind.CODE,blocks[8].kind)
        val runs=RichMarkdown.inline.findAll(blocks[3].text).toList()
        assertEquals("变形",runs.first().groupValues[2])
        assertEquals("x^2",runs.last().groupValues[3])
        assertFalse(RichMarkdown.valid("\\frac{a}{"))
        assertTrue(RichMarkdown.inline.containsMatchIn("\\(x+1\\)"))
    }

    @Test fun oldAndRichCardsRoundTrip() {
        val doc=NotebookDoc()
        val old=TextCard(x=2f,y=3f,text="原文")
        doc.currentPage().texts.add(old)
        val json=NotebookJson.toJson(doc)
        val obj=json.getJSONArray("pages").getJSONObject(0).getJSONArray("texts").getJSONObject(0)
        listOf("width","richMarkdown","bgColor").forEach { obj.remove(it) }
        assertEquals(old,NotebookJson.fromJson(json).currentPage().texts.single())
        val card=old.copy(text="**完整**".repeat(301),width=680f,richMarkdown=true,bgColor=123)
        doc.currentPage().texts.add(card)
        assertEquals(card,NotebookJson.fromJson(NotebookJson.toJson(doc)).currentPage().texts.last())
        val store=MediaBlobStore(java.io.File("build/test-blobs"), JetpackInkBridge)
        assertEquals(card,store.import(store.export(doc)).currentPage().texts.last())
    }

    @Test fun cornersAndHitBounds() {
        for(left in listOf(false,true)) for(top in listOf(false,true)) {
            val t=TextCard(x=300f,y=500f,text="A",width=680f,richMarkdown=true)
            val drag=RichResize(300f,500f,680f,250f,26f,left,top,0f,0f)
            drag.apply(t,if(left) 120f else -120f,0f,true) {300f}
            assertEquals(560f,t.width)
            assertEquals(if(left) 420f else 300f,t.x)
            assertEquals(if(top) 450f else 500f,t.y)
            assertTrue(CardHitTester.containsText(t,t.x+559,t.y+299,t.width to 300f))
            assertFalse(CardHitTester.containsText(t,t.x+561,t.y+299,t.width to 300f))
        }
        val t=TextCard(x=80f,y=50f,text="A",width=1800f)
        RichResize(t.x,t.y,t.width,220f,26f,false,false,0f,0f).apply(t,-20f,0f,true){220f}
        assertTrue(t.x+t.width<=1240f && t.width<1800f)
    }
}
