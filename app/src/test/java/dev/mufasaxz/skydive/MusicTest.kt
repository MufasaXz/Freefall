package dev.mufasaxz.skydive

import android.app.SearchManager
import android.provider.MediaStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicTest {
    @Test
    fun directPlaybackUsesTheNamedMusicPlayer() {
        for ((text, pkg) in
            listOf(
                "Open Spotify and play Kesariya" to "com.spotify.music",
                "play Kesariya on Apple Music" to "com.apple.android.music",
                "open apple music, search for Kesariya and play the first result" to
                    "com.apple.android.music",
                "on YouTube Music play the song Kesariya" to
                    "com.google.android.apps.youtube.music",
                "can you open Spotify, play Kesariya" to "com.spotify.music",
                "play Kesariya on Amazon Music" to "com.amazon.mp3",
                "use JioSaavn to play Kesariya" to "com.jio.media.jiobeats",
                "open spotify search Kesariya then play it" to "com.spotify.music",
                "play Kesariya on soundcloud" to "com.soundcloud.android",
            )) {
            val music = requireNotNull(MusicRequest.parse(text)) { text }
            val intent = music.playIntent()
            assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, intent.action)
            assertEquals(text, pkg, intent.getPackage())
            assertEquals(text, "Kesariya", intent.getStringExtra(SearchManager.QUERY))
        }
        val apple = MusicRequest.parse("play Sun & Moon on Apple music")!!
        assertEquals(
            "https://music.apple.com/in/search?term=Sun%20%26%20Moon",
            apple.searchIntent("IN").dataString,
        )
    }

    @Test
    fun ignoresAmbiguousCommandsAndNegation() {
        for (s in
            listOf(
                "open spotify",
                "play this song on Spotify",
                "don't play Kesariya on Spotify",
                "play Kesariya on YouTube",
                "search for Kesariya on Spotify",
                "play jazz on Spotify then open camera",
                "open spotify and play something",
                "open Spotify and play music and send a message",
            )) assertNull(s, MusicRequest.parse(s))
    }

    @Test
    fun firstPlayableSongSkipsAdvertAndIgnoresStaleResults() {
        val music = MusicRequest.parse("Play Kesariya on Spotify")!!
        val tracks =
            listOf(
                Control("Kesariya", editable = true, value = "Kesariya"),
                Control("Kesariya • Sponsored", clickable = true),
                Control("Kesariya, Album", clickable = true),
                Control("Songs"),
                Control("Kesariya • Arijit Singh", clickable = true),
                Control("Kesariya remix", clickable = true),
            )
        assertEquals(4, music.firstSong(Page(2, tracks)))
        assertNull(music.firstSong(Page(2, tracks.drop(1))))
        assertNull(
            music.firstSong(Page(2, tracks.take(4) + Control("Another track", clickable = true)))
        )
        assertTrue(music.playing(Page(2, tracks + Control("Pause Kesariya", clickable = true))))
        assertFalse(music.playing(Page(2, tracks + Control("Pause other", clickable = true))))
    }
}
