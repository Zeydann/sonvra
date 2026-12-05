package app.sonvra.source.ytmusic

import app.sonvra.core.domain.QualityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeMusicMapperTest {

    @Test
    fun extractsVideoIdFromEveryPublicUrlShape() {
        assertEquals("dQw4w9WgXcQ", YoutubeMusicMapper.videoIdFromUrl(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        ))
        assertEquals("dQw4w9WgXcQ", YoutubeMusicMapper.videoIdFromUrl(
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVM",
        ))
        assertEquals("dQw4w9WgXcQ", YoutubeMusicMapper.videoIdFromUrl(
            "https://youtu.be/dQw4w9WgXcQ?t=30",
        ))
        assertNull(YoutubeMusicMapper.videoIdFromUrl("https://example.com/watch?v=x"))
        assertNull(YoutubeMusicMapper.videoIdFromUrl("https://www.youtube.com/watch?v="))
        assertNull(YoutubeMusicMapper.videoIdFromUrl(null))
    }

    @Test
    fun lowPicksTheSmallestAndHighPicksTheLargest() {
        val bitrates = listOf(48, 128, 256)
        assertEquals(0, YoutubeMusicMapper.selectAudioIndex(bitrates, QualityLevel.LOW))
        assertEquals(2, YoutubeMusicMapper.selectAudioIndex(bitrates, QualityLevel.HIGH))
        assertEquals(2, YoutubeMusicMapper.selectAudioIndex(bitrates, QualityLevel.LOSSLESS))
    }

    @Test
    fun mediumPicksTheClosestTo128() {
        assertEquals(1, YoutubeMusicMapper.selectAudioIndex(listOf(48, 128, 256), QualityLevel.MEDIUM))
        assertEquals(1, YoutubeMusicMapper.selectAudioIndex(listOf(48, 192, 256), QualityLevel.MEDIUM))
        assertEquals(0, YoutubeMusicMapper.selectAudioIndex(listOf(96, 192), QualityLevel.MEDIUM))
    }

    @Test
    fun emptyBitrateListHasNoSelection() {
        assertNull(YoutubeMusicMapper.selectAudioIndex(emptyList(), QualityLevel.HIGH))
    }

    @Test
    fun artworkMustBeHttpsOnAGoogleImageHost() {
        assertTrue(YoutubeMusicMapper.artworkHostAllowed("https://i.ytimg.com/vi/x/hq.jpg"))
        assertTrue(YoutubeMusicMapper.artworkHostAllowed("https://lh3.googleusercontent.com/x=y"))
        assertTrue(YoutubeMusicMapper.artworkHostAllowed("https://yt3.ggpht.com/x"))
        assertFalse(YoutubeMusicMapper.artworkHostAllowed("http://i.ytimg.com/vi/x/hq.jpg"))
        assertFalse(YoutubeMusicMapper.artworkHostAllowed("https://evil.example/x.jpg"))
        assertFalse(YoutubeMusicMapper.artworkHostAllowed("https://ytimg.com.evil.example/x"))
    }
}
