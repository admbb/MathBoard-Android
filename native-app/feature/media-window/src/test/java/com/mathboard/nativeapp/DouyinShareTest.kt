package com.mathboard.nativeapp

import com.mathboard.nativeapp.network.*
import org.junit.Assert.*
import org.junit.Test

class DouyinShareTest {
    @Test fun share() {
        val s="4.21 复制打开抖音，看看【圆锥曲线】\nhttps://v.douyin.com/Ab-42_/。 12/23"
        assertTrue(VideoCoverResolver.looksLikeVideoInput(s))
        assertEquals("https://v.douyin.com/Ab-42_/",DouyinShare.extract(s))
        assertEquals("圆锥曲线",DouyinShare.title(s))
        val url="https://www.douyin.com/video/1234567890123456789"
        assertEquals(url,DouyinShare.extract("https://www.iesdouyin.com/share/video/1234567890123456789/?foo=1"))
        assertEquals(url,DouyinShare.extract("https://www.douyin.com/?modal_id=1234567890123456789"))
        assertEquals("抖音",VideoCoverResolver.buildEmbedSpec(url).platformLabel)
        assertNull(DouyinShare.extract("https://v.douyin.com.example.org/Abcd/"))
    }

    @Test fun officialPlayerForHistoricalCardsAndShortLinkFallback() {
        val link = "https://www.douyin.com/video/1234567890123456789"
        val spec = VideoCoverResolver.buildEmbedSpec(link)
        assertTrue(spec.useIframeWrapper)
        assertEquals("https://open.douyin.com/player/video?vid=1234567890123456789&autoplay=0", spec.embedUrl)
        assertEquals(link, spec.webFallbackUrl)
        assertFalse(VideoCoverResolver.buildEmbedSpec("https://v.douyin.com/AbCdEf/").useIframeWrapper)
        assertNull(DouyinShare.videoId(link.replace("https:", "http:")))
        assertNull(DouyinShare.videoId(link.replace(".com/", ".com:8443/")))
    }
}
