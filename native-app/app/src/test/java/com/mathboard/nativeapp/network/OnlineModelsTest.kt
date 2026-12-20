package com.mathboard.nativeapp.network

import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineModelsTest {
    @Test fun modelListAcceptsMixedDelimitersAndPreservesLegacyId() {
        assertEquals(listOf("old","model-A","model-B","model-C"),
            OnlineOcrClient.mergeIds(listOf("old"), "  model-A，model-B,old\r\nmodel-C; model-A  "))
    }
}
