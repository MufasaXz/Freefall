package dev.mufasaxz.skydive

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VoicePacksTest {
    @Test
    fun singleDependencyProgressAcrossFilesAndRetries() {
        val progress = VoicePacks.Progress(1000L)
        assertEquals("Downloading dependencies · 0%", progress.update(0))
        assertEquals("Downloading dependencies · 25%", progress.update(255))
        assertNull(progress.update(259))
        assertEquals("Downloading dependencies · 64%", progress.update(640))
        assertEquals("Connection interrupted · Retrying…", progress.retry())
        assertEquals("Downloading dependencies · 64%", progress.update(640))
        assertEquals("Downloading dependencies · 99%", progress.update(1000))
    }

    @Test
    fun rejectsBadDownload() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val zip = File(dir, "wake.tmp").apply { writeText("incomplete") }
            val packs = VoicePacks(dir)
            val error = runCatching { packs.install(VoicePacks.Pack.WAKE, zip) }.exceptionOrNull()
            assertTrue(error is IOException)
            assertFalse(packs.installed(VoicePacks.Pack.WAKE))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun realSpeechFiles() = runBlocking {
        val source = System.getenv("SKY_PACK_FIXTURES")
        val live = System.getenv("SKY_PACK_LIVE") == "1"
        org.junit.Assume.assumeTrue(source != null || live)
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val packs = VoicePacks(dir)
            if (!live) {
                for ((p, name) in
                    VoicePacks.Pack.entries.zip(
                        listOf("voice.zip", "commands.bin", "voice.tar.bz2", "india.zip")
                    )) {
                    packs.install(p, File(source, name).copyTo(File(dir, name)))
                }
            } else {
                packs.ensure(indian = true) { println(it) }
                assertFalse(packs.installed(VoicePacks.Pack.WAKE))
                packs.ensure { println(it) }
            }
            assertTrue(VoicePacks.Pack.entries.all { packs.installed(it) })
            packs.ensure { fail("Already installed") }
            packs.ensure(indian = true) { fail("Already installed") }
        } finally {
            dir.deleteRecursively()
        }
    }
}
