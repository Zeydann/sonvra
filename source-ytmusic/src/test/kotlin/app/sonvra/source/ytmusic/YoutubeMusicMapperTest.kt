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

    @Test
    fun thumbnailSizeIsRewrittenOnTheSameHostOnly() {
        val low = "https://yt3.googleusercontent.com/x=x=w120-h120-l90-rj"
        assertEquals(
            "https://yt3.googleusercontent.com/x=x=w544-h544-l90-rj",
            YoutubeMusicMapper.resizedArtworkUrl(low, 544),
        )
        assertEquals(
            "https://yt3.googleusercontent.com/x=x=w1200-h1200-l90-rj",
            YoutubeMusicMapper.resizedArtworkUrl(low, 1_200),
        )
        val ggpht = "https://yt3.ggpht.com/avatar=s176-c-k-c0x00ffffff-no-rj"
        assertEquals(
            "https://yt3.ggpht.com/avatar=w1200-h1200-l90-rj",
            YoutubeMusicMapper.resizedArtworkUrl(ggpht, 1_200),
        )
        // Non-Google or already-disallowed hosts are never rewritten.
        val foreign = "https://evil.example/a=w120-h120-l90-rj"
        assertEquals(foreign, YoutubeMusicMapper.resizedArtworkUrl(foreign, 544))
        assertEquals(low, YoutubeMusicMapper.resizedArtworkUrl(low, null))
    }

    @Test
    fun thumbnailCandidatesUpgradeToCleanHdRenditionsWithOriginalFallback() {
        val hq = "https://i.ytimg.com/vi/RmYCOm4ehKs/hqdefault.jpg?sqp=abc&rs=def"
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/RmYCOm4ehKs/maxresdefault.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/hq720.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/sddefault.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/hqdefault.jpg",
                hq,
            ),
            YoutubeMusicMapper.thumbnailCandidates(hq, 944),
        )
        val webp = "https://i.ytimg.com/vi_webp/RmYCOm4ehKs/hqdefault.webp?sqp=abc&rs=def"
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/RmYCOm4ehKs/maxresdefault.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/hq720.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/sddefault.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/hqdefault.jpg",
                webp,
            ),
            YoutubeMusicMapper.thumbnailCandidates(webp, 1_200),
        )
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/RmYCOm4ehKs/sddefault.jpg",
                "https://i.ytimg.com/vi/RmYCOm4ehKs/hqdefault.jpg",
                hq,
            ),
            YoutubeMusicMapper.thumbnailCandidates(hq, 300),
        )
        // A shelf tile already fits in the default rendition, so nothing changes.
        assertEquals(
            listOf(hq),
            YoutubeMusicMapper.thumbnailCandidates(hq, 172),
        )
    }

    @Test
    fun thumbnailCandidatesLeaveOtherUrlsAlone() {
        val avatar = "https://yt3.googleusercontent.com/x=x=w120-h120-l90-rj"
        assertEquals(listOf(avatar), YoutubeMusicMapper.thumbnailCandidates(avatar, 944))
        assertEquals(listOf(avatar), YoutubeMusicMapper.thumbnailCandidates(avatar, null))
        assertEquals(listOf(avatar), YoutubeMusicMapper.thumbnailCandidates(avatar, 0))
    }

    @Test
    fun playlistIdIsReadFromAlbumAndMixUrls() {
        assertEquals(
            "OLAK5uy_l3yCl4IOFKJ4vpj2jl6_gL3gZQOJPVP3w",
            YoutubeMusicMapper.playlistIdFromUrl(
                "https://music.youtube.com/playlist?list=OLAK5uy_l3yCl4IOFKJ4vpj2jl6_gL3gZQOJPVP3w",
            ),
        )
        assertEquals(
            "RDH3Kzh6RrnMc",
            YoutubeMusicMapper.playlistIdFromUrl(
                "https://www.youtube.com/watch?v=H3Kzh6RrnMc&list=RDH3Kzh6RrnMc",
            ),
        )
        assertNull(YoutubeMusicMapper.playlistIdFromUrl(null))
    }
}
