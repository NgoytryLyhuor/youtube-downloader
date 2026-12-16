package com.ytdl.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpMirrorUpdaterTest {

    @Test
    fun isValidYtDlpBinary_acceptsZipAndShebangAboveMinSize() {
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        val shebangHeader = "#!/u".toByteArray()
        assertTrue(YtDlpMirrorUpdater.isValidYtDlpBinary(zipHeader, 200_000L))
        assertTrue(YtDlpMirrorUpdater.isValidYtDlpBinary(shebangHeader, 200_000L))
    }

    @Test
    fun isValidYtDlpBinary_rejectsHtmlErrorOrTinyFile() {
        val htmlHeader = "<!DO".toByteArray()
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        assertFalse(YtDlpMirrorUpdater.isValidYtDlpBinary(htmlHeader, 200_000L))
        assertFalse(YtDlpMirrorUpdater.isValidYtDlpBinary(zipHeader, 1024L))
        assertFalse(YtDlpMirrorUpdater.isValidYtDlpBinary(byteArrayOf(), 200_000L))
    }
}
