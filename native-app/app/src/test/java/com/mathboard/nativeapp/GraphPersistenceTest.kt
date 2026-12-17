package com.mathboard.nativeapp

import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.storage.NotebookJson
import org.junit.Assert.assertEquals
import org.junit.Test

class GraphPersistenceTest {
    @Test fun graphSettingsRoundTrip() {
        val card = GraphCard(
            x = 12f,
            y = 34f,
            expressions = listOf("x^2", "sin(x)"),
            markers = listOf(-1.0 to 1.0),
            colors = listOf(0xFF123456.toInt(), 0x80445566.toInt()),
            hidden = setOf(1),
            degrees = true,
            inputs = listOf("y = x²", "f(x)=sin(x)")
        )
        val doc = NotebookDoc().also { it.currentPage().graphs.add(card) }

        assertEquals(card, NotebookJson.fromJson(NotebookJson.toJson(doc)).currentPage().graphs.single())
    }

    @Test fun oldGraphWithoutNewFieldsUsesDefaultsAndKeepsMarkers() {
        val card = GraphCard(x = 1f, y = 2f, expressions = listOf("x+1"), markers = listOf(-1.0 to 0.0))
        val doc = NotebookDoc().also { it.currentPage().graphs.add(card) }
        val json = NotebookJson.toJson(doc)
        val graph = json.getJSONArray("pages").getJSONObject(0).getJSONArray("graphs").getJSONObject(0)
        graph.remove("colors")
        graph.remove("hidden")
        graph.remove("degrees")
        graph.remove("inputs")

        assertEquals(card, NotebookJson.fromJson(json).currentPage().graphs.single())
    }

    @Test fun hiddenIndicesOutsideExpressionListAreDiscarded() {
        val doc = NotebookDoc().also {
            it.currentPage().graphs.add(GraphCard(x = 0f, y = 0f, expressions = listOf("x", "x+1")))
        }
        val json = NotebookJson.toJson(doc)
        val graph = json.getJSONArray("pages").getJSONObject(0).getJSONArray("graphs").getJSONObject(0)
        graph.put("hidden", org.json.JSONArray().put(-1).put(1).put(2).put(999))

        assertEquals(setOf(1), NotebookJson.fromJson(json).currentPage().graphs.single().hidden)
    }
}
