package com.surffountain.browser

import com.surffountain.browser.contentdownloader.AssetClassifier
import com.surffountain.browser.contentdownloader.AssetType
import org.junit.Assert.assertEquals
import org.junit.Test

class AssetClassifierTest {

    @Test
    fun classifiesByExtension() {
        assertEquals(AssetType.IMAGE, AssetClassifier.classify("https://a.com/x/pic.JPG", null))
        assertEquals(AssetType.VIDEO, AssetClassifier.classify("https://a.com/v/clip.mp4?token=1", null))
        assertEquals(AssetType.VIDEO, AssetClassifier.classify("https://a.com/live/index.m3u8", "fetch"))
        assertEquals(AssetType.AUDIO, AssetClassifier.classify("https://a.com/s.flac", null))
        assertEquals(AssetType.DOCUMENT, AssetClassifier.classify("https://a.com/doc.pdf#page=2", null))
        assertEquals(AssetType.CODE, AssetClassifier.classify("https://a.com/app.min.js", null))
        assertEquals(AssetType.FONT, AssetClassifier.classify("https://a.com/f.woff2", null))
        assertEquals(AssetType.ARCHIVE, AssetClassifier.classify("https://a.com/d.zip", null))
    }

    @Test
    fun extensionWinsOverHint() {
        assertEquals(AssetType.IMAGE, AssetClassifier.classify("https://a.com/p.png", "script"))
    }

    @Test
    fun fallsBackToHintWhenThereIsNoExtension() {
        assertEquals(AssetType.IMAGE, AssetClassifier.classify("https://cdn.a.com/image/123", "img"))
        assertEquals(AssetType.CODE, AssetClassifier.classify("https://a.com/bundle", "script"))
        assertEquals(AssetType.OTHER, AssetClassifier.classify("https://a.com/api/items", "fetch"))
        assertEquals(AssetType.OTHER, AssetClassifier.classify("https://a.com/page", null))
    }

    @Test
    fun extractsFileNameAndHost() {
        assertEquals("pic.jpg", AssetClassifier.fileNameOf("https://img.a.com/x/y/pic.jpg?w=200#top"))
        assertEquals("img.a.com", AssetClassifier.hostOf("https://img.a.com:8080/x/y/pic.jpg"))
        assertEquals("a.com", AssetClassifier.fileNameOf("https://a.com"))
        assertEquals("a.com", AssetClassifier.hostOf("https://user:pw@a.com/x"))
    }

    @Test
    fun extensionIgnoresQueryAndDotsInHost() {
        assertEquals("", AssetClassifier.extensionOf("https://a.com/download?file=x.zip"))
        assertEquals("", AssetClassifier.extensionOf("https://www.a.com"))
        assertEquals("gz", AssetClassifier.extensionOf("https://a.com/a/b.tar.gz"))
    }
}
