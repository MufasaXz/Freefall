package dev.mufasaxz.freefall

import android.graphics.*
import android.view.*
import android.widget.TextView
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilePageTest {
    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @Test
    fun severalMatchesAreListedWithTheirFolderAndSize() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().clear().putBoolean("metBlu9", true).putBoolean("setup", true).putBoolean("handsFree", false).commit()
        val ui = Robolectric.buildActivity(Main::class.java).setup().get()
        val day = java.time.LocalDate.now().atTime(10, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond()
        val hunt = FileDesk.Hunt(FileTask.parse("find budget") { false }!!, FilePlaces(), null, null, null)
        hunt.stage = FileDesk.Stage.PICK
        hunt.found = listOf(
            FileFinder.Found("Physics budget 2026.pdf", "Documents", 1_843_200, day, "application/pdf", null),
            FileFinder.Found("holiday budget.xlsx", "Download", 48_128, day, null, null),
        )
        FileDesk::class.java.getDeclaredField("hunt").apply { isAccessible = true }.set(sky.engine.desk, hunt)
        Main::class.java.getDeclaredMethod("showPage", String::class.java).apply { isAccessible = true }.invoke(ui, "files")
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        Shadows.shadowOf(ui.mainLooper).idleFor(Duration.ofMillis(2500))
        root.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 720, 1536)
        val words = all(root).filterIsInstance<TextView>().map { it.text.toString() }.toList()
        assertTrue(words.toString(), "Which one?" in words && "holiday budget.xlsx" in words)
        assertTrue(words.any { it.startsWith("Documents") && "MB" in it })
        System.getenv("SKY_RENDER_DIR")?.let {
            val img = Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(img))
            File(it, "files.png").outputStream().use { o -> img.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
    }
}
