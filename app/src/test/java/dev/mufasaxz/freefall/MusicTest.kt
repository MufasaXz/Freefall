package dev.mufasaxz.freefall

import android.app.SearchManager
import android.graphics.Rect
import android.os.Looper
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.time.Duration
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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
                "open aplle music and play Kesariya" to "com.apple.android.music",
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
        val byArtist = MusicRequest.parse("Play Kesariya by Arijit Singh on Spotify")!!
        val stale =
            listOf(
                Control(byArtist.query, editable = true, value = byArtist.query),
                Control("Songs"),
                Control("Channa Mereya • Arijit Singh", clickable = true),
            )
        assertNull(byArtist.firstSong(Page(3, stale)))
        assertEquals(3, byArtist.firstSong(Page(3, stale + tracks[4])))
    }

    @Test
    fun playerHomeFallsBackToSearchOnceAndResultsStartWithoutWaitingForHome() {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", false).commit()
        val clock = shadowOf(Looper.getMainLooper())
        val request = requireNotNull(MusicRequest.parse("Open Spotify and play Kesariya"))
        val pkg = request.player.pkg
        var searches = 0
        var taps = 0
        fun item(text: String, y: Int, click: (() -> Unit)? = null): Node {
            val node =
                Node.obtain().apply {
                    packageName = pkg
                    this.text = text
                    isVisibleToUser = true
                    isEnabled = true
                    isClickable = click != null
                    setBoundsInScreen(Rect(10, y, 420, y + 40))
                }
            shadowOf(node).setRefreshReturnValue(true)
            if (click != null)
                shadowOf(node).setOnPerformActionListener { action, _ ->
                    if (action == Node.ACTION_CLICK) click()
                    action == Node.ACTION_CLICK
                }
            return node
        }
        fun page(vararg nodes: Node) {
            val root = item("", 0)
            nodes.forEach { shadowOf(root).addChild(it) }
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            (nodes.toList() + root).forEach { seal.invoke(it, true) }
            shadowOf(screen).setRootInActiveWindow(root)
        }
        fun field(text: String) =
            item(text, 15).apply {
                isEditable = true
                hintText = "Search"
                viewIdResourceName = "$pkg:id/search"
            }
        fun results() {
            page(
                field(request.query),
                item("Songs", 200),
                item("Kesariya, sponsored", 300) { fail("Clicked ad") },
                item("Kesariya • Arijit Singh", 400) {
                    taps++
                    page(item("Pause Kesariya", 100))
                },
                item("Kesariya Remix", 500) { fail("Clicked second song") },
            )
        }
        fun play(limit: Long) {
            val result =
                CoroutineScope(Dispatchers.Main.immediate).async {
                    Navigation(screen, pkg).playFirst(request) { false }
                }
            clock.idleFor(Duration.ofMillis(limit))
            assertTrue(result.isCompleted)
            assertEquals("Playback started.", runBlocking { result.await() })
        }
        try {
            page(
                item("Search", 610) {
                    searches++
                    val input = field("")
                    shadowOf(input).setOnPerformActionListener { action, args ->
                        if (action == Node.ACTION_SET_TEXT) {
                            assertEquals(
                                request.query,
                                args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE),
                            )
                            results()
                        }
                        action == Node.ACTION_SET_TEXT
                    }
                    page(input)
                }
            )
            play(1500)
            assertEquals(1, taps)
            assertEquals(1, searches)
            results()
            play(300)
            assertEquals(2, taps)
            assertEquals(1, searches)
        } finally {
            host.destroy()
        }
    }
}
