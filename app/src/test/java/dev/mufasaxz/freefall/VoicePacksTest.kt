package dev.mufasaxz.freefall

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VoicePacksTest {
    @Test
    fun singleDependencyProgressAcrossFilesAndRetries() {
        val progress = VoicePacks.Progress(1000L)
        assertEquals(DownloadStep(0), progress.update(0))
        assertEquals(DownloadStep(25), progress.update(255))
        assertNull(progress.update(259))
        assertEquals(DownloadStep(64), progress.update(640))
        assertEquals(DownloadStep(64, "Connection interrupted · Retrying…"), progress.retry())
        assertEquals(DownloadStep(64), progress.update(640))
        assertEquals(DownloadStep(99), progress.update(1000))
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
    fun aLanguageIsCheckedThenUnpacked() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val packs = VoicePacks(dir)
            val words = ByteArray(300_000) { (it % 251).toByte() }
            val file = File(dir, "speech.partial").apply { java.util.zip.GZIPOutputStream(outputStream()).use { it.write(words) } }
            val sha = java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            val good = SpeechPack("test", file.length(), words.size.toLong(), sha, "en")
            assertTrue(runCatching { packs.install(good.copy(sha = "0".repeat(64)), file) }.exceptionOrNull() is IOException)
            assertTrue(runCatching { packs.install(good.copy(full = 9L), file) }.exceptionOrNull() is IOException)
            assertFalse(packs.file(good).exists())
            packs.install(good, file)
            assertTrue(packs.installed(good))
            assertArrayEquals(words, packs.file(good).readBytes())
            assertEquals(listOf("test.tzf"), File(dir, "hearing").list()!!.toList())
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
                    (VoicePacks.Pack.entries + SpeechPacks.needed(listOf("hi", "en"))).zip(
                        listOf("voice.zip", "voice.tar.bz2", "india.zip", "tinylid.bin.gz", "hi-mr-ur.tzf.gz", "en-es-it-pt.tzf.gz")
                    )) {
                    File(source, name).copyTo(File(dir, "${p.key}.partial"))
                }
                for (indian in listOf(true, false)) {
                    val steps = mutableListOf<DownloadStep>()
                    packs.ensure(indian, spoken = listOf("hi", "en")) { step ->
                        if (step.ready) {
                            val wake = if (indian) VoicePacks.Pack.INDIA else VoicePacks.Pack.WAKE
                            assertTrue(packs.installed(wake))
                            assertTrue(packs.heard(listOf("hi", "en")))
                            assertTrue(packs.installed(VoicePacks.Pack.SPEAKER))
                        }
                        steps += step
                    }
                    assertEquals(
                        listOf(DownloadStep(0), DownloadStep.finishing(), DownloadStep.complete()),
                        steps,
                    )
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
