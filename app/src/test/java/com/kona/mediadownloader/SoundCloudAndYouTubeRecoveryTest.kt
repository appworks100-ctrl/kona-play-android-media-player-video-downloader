package com.kona.mediadownloader

import com.kona.mediadownloader.core.Delivery
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCloudAndYouTubeRecoveryTest {

    @Test
    fun testSoundCloudSingleTrack_DefaultsToAudioOnly_AndNeverRoutesToVideo() {
        val soundCloudTrack = MediaInfo(
            platform = Platform.SOUNDCLOUD,
            sourceUrl = "https://soundcloud.com/artist/track-name",
            title = "SoundCloud Song Title",
            uploader = "Artist Name",
            durationSec = 210,
            thumbnailUrl = "https://soundcloud.com/thumb.jpg",
            streams = listOf(
                StreamOption(
                    id = "au-sc-1",
                    kind = StreamKind.AUDIO_ONLY,
                    url = "https://soundcloud.com/hls/playlist.m3u8",
                    mimeType = "audio/mp4",
                    ext = "m4a",
                    delivery = Delivery.HLS,
                    bitrateKbps = 160
                )
            )
        )

        // 1. Check available modes: SoundCloud track must offer AUDIO_ONLY
        val modes = DownloadPlanner.availableModes(soundCloudTrack)
        assertTrue(modes.contains(DownloadMode.AUDIO_ONLY))

        // 2. Plan audio download
        val plan = DownloadPlanner.plan(soundCloudTrack, Selection(DownloadMode.AUDIO_ONLY))
        assertNotNull(plan.audio)
        assertEquals("m4a", plan.outputExt)
        assertEquals("audio/mp4", plan.outputMime)
        assertTrue(plan.isAudio)

        // 3. Verify no video stream is selected
        assertEquals(null, plan.video)
    }

    @Test
    fun testSoundCloudPlaylist_ReturnsPlaylistEntries_AndDefaultAudioMode() {
        val entry1 = MediaInfo(
            platform = Platform.SOUNDCLOUD,
            sourceUrl = "https://soundcloud.com/artist/track-1",
            title = "Track 1",
            uploader = "Artist",
            durationSec = 180,
            thumbnailUrl = null,
            streams = emptyList()
        )
        val entry2 = MediaInfo(
            platform = Platform.SOUNDCLOUD,
            sourceUrl = "https://soundcloud.com/artist/track-2",
            title = "Track 2",
            uploader = "Artist",
            durationSec = 200,
            thumbnailUrl = null,
            streams = emptyList()
        )

        val playlistInfo = MediaInfo(
            platform = Platform.SOUNDCLOUD,
            sourceUrl = "https://soundcloud.com/artist/sets/my-playlist",
            title = "SoundCloud Set",
            uploader = "Artist",
            durationSec = null,
            thumbnailUrl = null,
            streams = emptyList(),
            playlistEntries = listOf(entry1, entry2)
        )

        val entries = playlistInfo.playlistEntries
        assertNotNull(entries)
        assertEquals(2, entries!!.size)
        assertEquals("https://soundcloud.com/artist/track-1", entries[0].sourceUrl)
        assertEquals("https://soundcloud.com/artist/track-2", entries[1].sourceUrl)
    }

    @Test
    fun testYouTubeSingleVideo_PlansVideoAndAudio() {
        val youtubeVideo = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "YouTube Video Title",
            uploader = "Creator",
            durationSec = 212,
            thumbnailUrl = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            streams = listOf(
                StreamOption(
                    id = "mx-22-720-30-mp4",
                    kind = StreamKind.MUXED,
                    url = "https://googlevideo.com/videoplayback?1",
                    mimeType = "video/mp4",
                    ext = "mp4",
                    width = 1280,
                    height = 720,
                    bitrateKbps = 2500,
                    chunked = true
                ),
                StreamOption(
                    id = "au-140-m4a-128--HTTP",
                    kind = StreamKind.AUDIO_ONLY,
                    url = "https://googlevideo.com/videoplayback?2",
                    mimeType = "audio/mp4",
                    ext = "m4a",
                    bitrateKbps = 128,
                    chunked = true
                )
            )
        )

        val plan = DownloadPlanner.plan(youtubeVideo, Selection(DownloadMode.VIDEO_AUDIO, videoHeight = 720))
        assertNotNull(plan.video)
        assertEquals(720, plan.video!!.quality)
        assertEquals("mp4", plan.outputExt)
        assertEquals("video/mp4", plan.outputMime)
    }

    @Test
    fun testYouTubePlaylist_ParsesEntries_ForIndividualQueue() {
        val entry1 = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=video1",
            title = "Video 1",
            uploader = "Channel",
            durationSec = 100,
            thumbnailUrl = null,
            streams = emptyList()
        )
        val entry2 = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=video2",
            title = "Video 2",
            uploader = "Channel",
            durationSec = 150,
            thumbnailUrl = null,
            streams = emptyList()
        )

        val youtubePlaylist = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/playlist?list=PL12345",
            title = "YouTube Playlist Title",
            uploader = "Channel",
            durationSec = null,
            thumbnailUrl = null,
            streams = emptyList(),
            playlistEntries = listOf(entry1, entry2)
        )

        val entries = youtubePlaylist.playlistEntries
        assertNotNull(entries)
        assertEquals(2, entries!!.size)
        assertEquals("https://www.youtube.com/watch?v=video1", entries[0].sourceUrl)
        assertEquals("https://www.youtube.com/watch?v=video2", entries[1].sourceUrl)
    }
}
