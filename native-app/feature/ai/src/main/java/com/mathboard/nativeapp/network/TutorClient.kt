package com.mathboard.nativeapp.network

import android.graphics.Bitmap
import com.mathboard.nativeapp.model.TeachingStage
import kotlinx.coroutines.flow.Flow

data class TutorUpdate(val text: String = "", val status: String = "")

interface TutorClient {
    fun getActiveProvider(): String
    fun setActiveProvider(provider: String)
    fun getModel(provider: String): String
    fun hasApiKey(provider: String = getActiveProvider()): Boolean
    fun isLanConfigured(): Boolean
    fun lanRevision(): Int
    suspend fun checkLanReady(): Boolean
    fun resetSession()
    fun supportsImages(provider: String): Boolean
    fun streamMathTutor(
        question: String,
        attachments: List<Bitmap> = emptyList(),
        providerOverride: String? = null,
        history: List<Pair<String, String>> = emptyList(),
        stage: TeachingStage = TeachingStage.MIDDLE
    ): Flow<TutorUpdate>
}
