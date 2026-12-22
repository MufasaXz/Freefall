package dev.mufasaxz.freefall

import android.graphics.*
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import java.io.File
import java.time.Duration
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
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatFlowTest {
    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @Test
    fun distinguishRequestsFromAdviceEvenWithAWakeName() {
        fun check(raw: String): Boolean {
            val words = ChatIntent.words(raw)
            return ChatIntent.first(words, Commands.request(words))
        }
        for (s in
            listOf(
                "hello pio",
                "hey hello",
                "Hey Blu, what is mitrochondira?",
                "How do I open Telegram?",
                "Where is Mumbai?",
                "Write a poem about a phone",
                "How do I send a message?",
                "don't open camera",
                "Can you explain Wi-Fi?",
            )) assertTrue(s, check(s))
        for (s in
            listOf(
                "Hey Blu, please open Telegram",
                "Hey, set an alarm for 7 am",
                "Draw a sleeping kitten",
                "What is on my screen?",
                "show me where to tap Search",
                "What is my battery level",
                "compare prices of blue shirts",
                "Hey Blu, take a picture",
            )) assertFalse(s, check(s))
        assertEquals(
            "open Telegram and type Hey Blu",
            Commands.request(ChatIntent.words("Hey Blu, open Telegram and type Hey Blu")),
        )
        assertFalse(ChatIntent.safe("my password is here"))
        val prompt = BluChat.prompt("and what next?", List(10) { "first $it" to "answer $it" })
        assertTrue(prompt.contains("answer 9"))
        assertFalse(prompt.contains("answer 5"))
    }

    @Test
    fun typedAndSpokenGreetingsStayInOneThreadUntilTheUserActs() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .putString("theme", "Night")
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        val input = all(root).filterIsInstance<EditText>().single()
        val looper = shadowOf(Looper.getMainLooper())
        fun frame(name: String, wait: Long, h: Int = 1536) {
            looper.idleFor(Duration.ofMillis(wait))
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, h)
            val bmp = Bitmap.createBitmap(720, h, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            System.getenv("SKY_RENDER_DIR")?.let {
                File(it, "$name.png").outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            bmp.recycle()
        }
        frame("chat-before", 1400)
        input.setText("hello pio")
        input.onEditorAction(EditorInfo.IME_ACTION_SEND)
        frame("chat-move", 235)
        frame("chat-hello", 1100)
        assertTrue(ui.chatting)
        assertTrue(all(root).filterIsInstance<ChatPane>().single().height > 900)
        assertTrue(
            all(root).filterIsInstance<TextView>().any { it.text.contains("What’s on your mind") }
        )
        ui.submitVoice("Hey Blu, what can you do?")
        frame("chat", 2300)
        frame("chat-settled", 90)
        assertEquals(2, all(root).count { it.contentDescription == "Read Blu’s reply aloud" })
        assertNull(shadowOf(ui).nextStartedActivity)
        assertSame(ui, sky.ui)
        assertTrue(input.isShown)
        frame("chat-keyboard", 100, 850)
        assertTrue(all(root).filterIsInstance<ChatPane>().single().height in 400..715)
        ui.onBackPressedDispatcher.onBackPressed()
        assertFalse(ui.chatting)
        assertTrue(all(root).filterIsInstance<BluIntro>().single().isShown)
        sky.engine.run("hello")
        sky.engine.forgetOnLock()
        assertFalse(ui.chatting)
        sky.engine.run("hey")
        sky.engine.run("Hey Blu, draw a sleeping kitten")
        assertFalse(ui.chatting)
        assertTrue(all(root).any { it is DotSketch })
        host.pause().stop().destroy()
    }
}
