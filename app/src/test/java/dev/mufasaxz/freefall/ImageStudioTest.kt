package dev.mufasaxz.freefall

import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageStudioTest {
    private val app
        get() = RuntimeEnvironment.getApplication() as Sky

    private fun views(root: View): Sequence<View> = sequence {
        yield(root)
        if (root is ViewGroup)
            for (i in 0 until root.childCount) yieldAll(views(root.getChildAt(i)))
    }

    @Test
    fun intentDoesNotCarryPrivatePromptOrPhoto() {
        val words = "What is on this receipt?"
        val uri = Uri.parse("content://documents/private/receipt.jpg")
        ImageStudio.open(app, words, uri, false)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(ImageStudio::class.java.name, intent.component?.className)
        assertNull(intent.data)
        assertNull(intent.clipData)
        assertEquals(setOf("draft"), intent.extras!!.keySet())
        assertTrue(intent.getStringExtra("draft").orEmpty().matches(Regex("[a-f0-9-]{36}")))
        val host = Robolectric.buildActivity(ImageStudio::class.java, intent).setup()
        val root = host.get().findViewById<ViewGroup>(android.R.id.content)
        val editor = views(root).filterIsInstance<EditText>().single()
        assertEquals(words, editor.text.toString())
        assertFalse(editor.isSaveEnabled)
        val labels = views(root).filterIsInstance<TextView>().toList()
        assertTrue(labels.any { it.text == "Ask about a photo" })
        assertTrue(labels.any { it.text.startsWith("Connect Gemini") })
        assertFalse(labels.any { it.text == "Save to Pictures" && it.visibility == View.VISIBLE })
        assertFalse(views(root).filterIsInstance<ImageBloom>().single().working)
        assertNull(shadowOf(host.get()).nextStartedActivity)
        host.pause().stop().destroy()
    }

    @Test
    fun dotsAreTimeBasedAndRepeatable() {
        val dots = ImageBloom(app).apply { layout(0, 0, 660, 380) }
        fun frame(t: Float): Bitmap =
            Bitmap.createBitmap(660, 380, Bitmap.Config.ARGB_8888).also {
                dots.render(Canvas(it), t)
            }
        assertFalse(frame(0f).sameAs(frame(.6f)))
        assertTrue(frame(2f).sameAs(frame(2f)))
    }

    @Test
    fun encodedPhotoAndPreviewRespectSourceBounds() {
        val photo =
            Bitmap.createBitmap(2520, 1260, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.MAGENTA)
            }
        val jpeg = ImageStudio.attachment(photo)
        val created = ImageStudio.preview(jpeg)
        assertEquals("image/jpeg", created.mime)
        assertSame(jpeg, created.bytes)
        assertEquals(1800, created.preview.width)
        assertEquals(900, created.preview.height)
        assertThrows(IllegalArgumentException::class.java) {
            ImageStudio.preview(byteArrayOf(1, 2, 3))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ImageStudio.preview(ByteArray(8 * 1024 * 1024 + 1))
        }
        val invalid = Bitmap.createBitmap(4200, 12, Bitmap.Config.ARGB_8888)
        assertThrows(IllegalArgumentException::class.java) {
            ImageStudio.preview(ImageStudio.attachment(invalid))
        }
    }

    @Test
    @Config(sdk = [30])
    fun olderDevicesProvideAReason() {
        val host =
            Robolectric.buildActivity(ImageStudio::class.java, Intent(app, ImageStudio::class.java))
                .setup()
        val labels = views(host.get().window.decorView).filterIsInstance<TextView>().toList()
        assertTrue(labels.any { it.text.contains("Android 12") })
        assertFalse(labels.single { it.text == "Generate image" }.isEnabled)
        host.pause().stop().destroy()
    }
}
