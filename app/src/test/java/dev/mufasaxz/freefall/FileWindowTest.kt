package dev.mufasaxz.freefall

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class FileWindowTest {
    private fun data(n: Int, value: String, end: Int = 2) =
        JSONObject()
            .put("index", n)
            .put("until", end)
            .put("bytes", PairedFiles.encoded(value.encodeToByteArray()))

    private fun end(value: String) =
        JSONObject()
            .put("index", 2)
            .put("size", value.length)
            .put(
                "digest",
                PairedFiles.encoded(
                    MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
                ),
            )

    @Test
    fun restoreOrderAndCheckContent() {
        val stream = ByteArrayOutputStream()
        val receiver = FileWindow(6, stream)
        assertNull(receiver.append(data(1, "def")))
        assertEquals(0, stream.size())
        assertEquals(2, receiver.append(data(0, "abc")))
        receiver.verify(end("abcdef"))
        assertEquals("abcdef", stream.toString())
    }

    @Test
    fun noDuplicateMissingOversizedOrCorruptData() {
        fun receiver() = FileWindow(6, ByteArrayOutputStream())
        fun invalid(block: FileWindow.() -> Unit) =
            assertThrows(IllegalArgumentException::class.java) { receiver().block() }
        invalid {
            append(data(0, "abc"))
            append(data(0, "abc"))
        }
        invalid {
            append(data(0, "abc"))
            verify(end("abcdef"))
        }
        invalid { append(data(1, "abcdefgh")) }
        invalid { append(data(0, "x", 99)) }
        invalid {
            append(data(0, "abc"))
            append(data(1, "ggg"))
            verify(end("abcdef"))
        }
        invalid {
            append(data(0, "a"))
            append(data(1, "z"))
            verify(end("az"))
        }
        assertFalse(PairedFiles.safeName("../a/\u202e.txt").contains("/"))
    }
}
