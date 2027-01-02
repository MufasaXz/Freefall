package dev.mufasaxz.freefall.control.root

import android.content.Context
import android.graphics.Rect
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency persistent root shell for direct phone control when root is granted.
 *
 * Unlike [RootShell.execute], which spawns a fresh `su` process per command, this keeps a single
 * `su -mm` session open with sentinel framing so taps, swipes, and key events execute in a few
 * milliseconds. Every command still passes [rootCommandProblem] and checks [RootAccess.isGranted].
 */
object FastRootControl {
    private const val DEFAULT_TIMEOUT_MS = 4_000L
    private const val MAX_OUTPUT_CHARS = 32 * 1024
    private const val SENTINEL_PREFIX = "__FREEFALL_RC_"

    private val seq = AtomicInteger(0)
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "freefall-fast-root").apply { isDaemon = true }
    }

    @Volatile
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    /** Outcome of a single command sent over the persistent root session. */
    data class FastResult(
        val ok: Boolean,
        val exitCode: Int,
        val output: String,
        val timedOut: Boolean = false,
        val code: String = "",
    )

    fun isReady(): Boolean = RootAccess.isGranted

    /** Injects a fast screen tap at display pixels (x, y). */
    fun tap(x: Int, y: Int): FastResult =
        run("input tap ${x.coerceAtLeast(0)} ${y.coerceAtLeast(0)}")

    /** Injects a long press at display pixels (x, y). */
    fun longPress(x: Int, y: Int, durationMs: Int = 600): FastResult {
        val sx = x.coerceAtLeast(0)
        val sy = y.coerceAtLeast(0)
        val dur = durationMs.coerceIn(250, 3_000)
        return run("input swipe $sx $sy $sx $sy $dur")
    }

    /** Injects a swipe/drag from (x1, y1) to (x2, y2). */
    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 260): FastResult {
        val dur = durationMs.coerceIn(80, 2_000)
        return run(
            "input swipe ${x1.coerceAtLeast(0)} ${y1.coerceAtLeast(0)} " +
                "${x2.coerceAtLeast(0)} ${y2.coerceAtLeast(0)} $dur"
        )
    }

    /** Dispatches a directional swipe inside [bounds] (or full screen if null). */
    fun swipeDirection(
        direction: String,
        bounds: Rect?,
        screenWidth: Int,
        screenHeight: Int,
        durationMs: Int = 260,
    ): FastResult {
        val rect = bounds?.takeIf { it.width() > 40 && it.height() > 40 }
            ?: Rect(0, 0, screenWidth.coerceAtLeast(100), screenHeight.coerceAtLeast(100))
        val cx = rect.centerX()
        val cy = rect.centerY()
        val dx = (rect.width() * 0.32f).toInt().coerceAtLeast(24)
        val dy = (rect.height() * 0.32f).toInt().coerceAtLeast(24)
        return when (direction.lowercase()) {
            "up" -> swipe(cx, cy + dy, cx, cy - dy, durationMs)
            "down" -> swipe(cx, cy - dy, cx, cy + dy, durationMs)
            "left" -> swipe(cx + dx, cy, cx - dx, cy, durationMs)
            "right" -> swipe(cx - dx, cy, cx + dx, cy, durationMs)
            else -> FastResult(ok = false, exitCode = -1, output = "Unknown direction: $direction", code = "BAD_ARGS")
        }
    }

    /** Sends a keyevent by Android KeyEvent code (e.g. 4=BACK, 3=HOME, 187=RECENTS). */
    fun keyEvent(keyCode: Int): FastResult = run("input keyevent ${keyCode.coerceAtLeast(0)}")

    /** Sends a global accessibility navigation action via root keyevent fallback. */
    fun performGlobalFallback(globalAction: Int): Boolean {
        if (!RootAccess.isGranted) return false
        val code = RootShellParsers.keyEventForGlobalAction(globalAction) ?: return false
        return keyEvent(code).ok
    }

    /** Types literal text using Android's `input text` command with safe shell escaping. */
    fun inputText(text: String): FastResult =
        run("input text ${RootShellParsers.escapeInputText(text)}")

    /** Returns the device's active display size (Override > Physical). */
    fun displaySize(): Pair<Int, Int>? {
        val res = run("wm size", timeoutMs = 2_000L)
        return if (res.ok) RootShellParsers.parseWmSize(res.output) else null
    }

    /** Returns the currently focused package and component name if readable. */
    fun focusedWindow(): Pair<String, String>? {
        val res = run("dumpsys window displays | grep -E 'mCurrentFocus|mFocusedApp' | head -n 4", timeoutMs = 2_500L)
        return if (res.ok) RootShellParsers.parseFocusedComponent(res.output) else null
    }

    /** Launches an app's main launcher activity via `monkey` as a fast root fallback. */
    fun launchPackage(packageName: String): FastResult {
        if (!packageName.matches(Regex("[A-Za-z0-9._]+"))) {
            return FastResult(ok = false, exitCode = -1, output = "Invalid package name", code = "BAD_ARGS")
        }
        return run("monkey -p $packageName -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1")
    }

    /** Executes [command] asynchronously without blocking the caller or the root worker thread. */
    fun runAsync(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS, onResult: (FastResult) -> Unit) {
        Thread({ onResult(run(command, timeoutMs)) }, "freefall-fast-root-call").apply {
            isDaemon = true
            start()
        }
    }

    /** Warm-starts the persistent shell after root has been confirmed. */
    fun warmUp(context: Context) {
        Thread({
            RootAccess.initialize(context)
            if (RootAccess.isGranted) {
                run("echo ok", timeoutMs = 2_000L)
            }
        }, "freefall-fast-root-init").apply {
            isDaemon = true
            start()
        }
    }

    /** Executes [command] synchronously on the caller's background thread using the persistent shell. */
    @Synchronized
    fun run(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): FastResult {
        val problem = rootCommandProblem(command)
        if (problem != null) {
            return FastResult(ok = false, exitCode = -1, output = problem, code = "ROOT_COMMAND_REFUSED")
        }
        if (!RootAccess.isGranted) {
            return FastResult(ok = false, exitCode = -1, output = "Root access is not granted.", code = "ROOT_REQUIRED")
        }
        val future = worker.submit<FastResult> { executeLocked(command.trim()) }
        return try {
            future.get(timeoutMs.coerceIn(400L, 15_000L), TimeUnit.MILLISECONDS)
        } catch (_: java.util.concurrent.TimeoutException) {
            future.cancel(true)
            closeSession()
            FastResult(ok = false, exitCode = -1, output = "Root command timed out.", timedOut = true, code = "ROOT_TIMED_OUT")
        } catch (err: Exception) {
            closeSession()
            FastResult(ok = false, exitCode = -1, output = err.message ?: "Root shell error", code = "ROOT_UNAVAILABLE")
        }
    }

    private fun executeLocked(command: String): FastResult {
        val proc = ensureSession()
            ?: return FastResult(ok = false, exitCode = -1, output = "Root shell unavailable.", code = "ROOT_UNAVAILABLE")
        val out = writer ?: return FastResult(ok = false, exitCode = -1, output = "Root shell closed.", code = "ROOT_UNAVAILABLE")
        val inp = reader ?: return FastResult(ok = false, exitCode = -1, output = "Root shell closed.", code = "ROOT_UNAVAILABLE")

        val token = "${SENTINEL_PREFIX}${seq.incrementAndGet()}_${UUID.randomUUID().toString().take(6)}:"
        return try {
            out.write(command)
            out.newLine()
            out.write("printf '%s%d\\n' '$token' $?")
            out.newLine()
            out.flush()

            val sb = StringBuilder()
            var exitCode = -1
            while (true) {
                val line = inp.readLine() ?: break
                if (line.startsWith(token)) {
                    exitCode = line.removePrefix(token).trim().toIntOrNull() ?: -1
                    break
                }
                if (sb.length < MAX_OUTPUT_CHARS) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(line)
                }
            }
            if (exitCode == -1 && !proc.isAlive) {
                val code = proc.exitValue()
                closeSession()
                if (code == 13 || code == 126 || code == 127) {
                    RootAccess.markDenied()
                    return FastResult(ok = false, exitCode = code, output = "Root denied.", code = "ROOT_REQUIRED")
                }
                return FastResult(ok = false, exitCode = code, output = sb.toString(), code = "ROOT_UNAVAILABLE")
            }
            FastResult(ok = exitCode == 0, exitCode = exitCode, output = sb.toString())
        } catch (err: Exception) {
            closeSession()
            FastResult(ok = false, exitCode = -1, output = err.message ?: "Root IO failed", code = "ROOT_UNAVAILABLE")
        }
    }

    private fun ensureSession(): Process? {
        val current = process
        if (current != null && current.isAlive && writer != null && reader != null) {
            return current
        }
        closeSession()
        return try {
            val pb = ProcessBuilder("su", "-mm").redirectErrorStream(true)
            val proc = pb.start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
            proc
        } catch (_: Exception) {
            closeSession()
            null
        }
    }

    fun closeSession() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { process?.destroy() }
        writer = null
        reader = null
        process = null
    }
}
