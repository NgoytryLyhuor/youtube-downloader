package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class VideoMetadataCacheTest {

    @Test
    fun cacheInvalidatesWhenFileModifiedOrResized() {
        VideoMetadataCache.clear()
        val tempFile = File.createTempFile("meta_test", ".mp4")
        try {
            tempFile.writeBytes(ByteArray(10))
            tempFile.setLastModified(1_700_000_000_000L)
            VideoMetadataCache.putCached(tempFile, VideoMetadata(durationMs = 15_000L, width = 1920, height = 1080))
            assertEquals(15_000L, VideoMetadataCache.getCached(tempFile)?.durationMs)

            tempFile.setLastModified(1_700_000_005_000L)
            assertNull(VideoMetadataCache.getCached(tempFile))
        } finally {
            tempFile.delete()
            VideoMetadataCache.clear()
        }
    }

    @Test
    fun formatDurationAndResolution_formatsAccurately() {
        assertEquals("", VideoMetadataCache.formatDuration(0L))
        assertEquals("0:45", VideoMetadataCache.formatDuration(45_000L))
        assertEquals("1:02:03", VideoMetadataCache.formatDuration(3_723_000L))

        assertEquals("", VideoMetadataCache.formatResolution(0, 0))
        assertEquals("1080p", VideoMetadataCache.formatResolution(1920, 1080))
        assertEquals("720p", VideoMetadataCache.formatResolution(1280, 720))
        assertEquals("4K", VideoMetadataCache.formatResolution(3840, 2160))
    }
}
