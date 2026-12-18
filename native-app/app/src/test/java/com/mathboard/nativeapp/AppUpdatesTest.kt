package com.mathboard.nativeapp

import com.mathboard.nativeapp.ui.gemini.AppUpdates
import org.junit.Assert.*
import org.junit.Test

class AppUpdatesTest {
    @Test fun validatesReleaseAsset() {
        val hash = "a".repeat(64)
        val json = """{"tag_name":"v7.19.0","assets":[{"name":"MathBoard-841-arm64.apk","digest":"sha256:$hash","size":123,"browser_download_url":"https://github.com/admbb/MathBoard-Android/releases/download/v7.19.0/MathBoard-841-arm64.apk"}]}"""
        val release = requireNotNull(AppUpdates.parse(json))
        assertEquals(841L, release.code)
        assertEquals(hash, release.digest)
        assertNull(AppUpdates.parse(json.replace("github.com/admbb", "example.com/admbb")))
        assertNull(AppUpdates.parse(json.replace("sha256:$hash", "sha256:bad")))
    }
}
