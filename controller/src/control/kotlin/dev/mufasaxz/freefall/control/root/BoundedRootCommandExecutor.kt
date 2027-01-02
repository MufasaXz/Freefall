package dev.mufasaxz.freefall.control.root

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs root commands with bounded output and a hard timeout. Output is truncated while it is
 * read, but the pipes are always drained so a child process never blocks on a full buffer.
 */
internal class BoundedRootCommandExecutor(
    private val rootAvailable: () -> Boolean = { RootAccess.isGranted },
    private val onRootDenied: () -> Unit = RootAccess::markDenied,
    private val processStarter: (String) -> Process = { script ->
        RootAccess.processBuilder(script)
            .redirectErrorStream(false)
            .start()
    },
) : AutoCloseable {
    private val activeProcesses = ConcurrentHashMap.newKeySet<Process>()
    private val closed = AtomicBoolean(false)

    fun execute(
        command: String,
        timeoutMillis: Long = DEFAULT_TIMEOUT_MS,
        maxOutputBytes: Int = DEFAULT_MAX_OUTPUT_BYTES,
        input: ByteArray? = null,
    ): Result {
        if (input != null && input.size > 128 * 1024) return Result.failed("ROOT_INPUT_LIMIT")
        if (closed.get()) return Result.failed("ROOT_EXECUTOR_CLOSED")
        if (!rootAvailable()) return Result.failed("ROOT_REQUIRED")
        val envelope = RootCommandEnvelope(command)
        val process = runCatching {
            processStarter(envelope.script)
        }.getOrElse {
            return Result.failed("ROOT_UNAVAILABLE")
        }
        if (!activeProcesses.add(process) || closed.get()) {
            terminate(process)
            return Result.failed("ROOT_EXECUTOR_CLOSED")
        }

        try {
        val stdoutSink = Sink(maxOutputBytes)
        val stderrSink = Sink(maxOutputBytes.coerceIn(1, MAX_MAX_OUTPUT_BYTES) + envelope.markerBytes)
        val stdoutReader = startReader(process.inputStream, stdoutSink)
        val stderrReader = startReader(process.errorStream, stderrSink)
        // The body travels over stdin so it never appears in the su/app_process argv.
        var inputWritten = true
        val inputThread = if (input == null) {
            runCatching { process.outputStream.close() }
            null
        } else {
            Thread {
                inputWritten = runCatching { process.outputStream.use { it.write(input) } }.isSuccess
            }.also { it.isDaemon = true; it.start() }
        }
        val completed = runCatching {
            process.waitFor(timeoutMillis.coerceIn(500L, MAX_TIMEOUT_MS), TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!completed) terminate(process)
        // Readers keep whatever arrived, even if a killed child still holds the pipe open.
        runCatching { stdoutReader.join(READER_JOIN_TIMEOUT_MS) }
        runCatching { stderrReader.join(READER_JOIN_TIMEOUT_MS) }
        inputThread?.let { runCatching { it.join(READER_JOIN_TIMEOUT_MS) } }
        val stdout = stdoutSink.snapshot()
        val stderr = stderrSink.snapshot()
        val rootOutput = envelope.inspect(stderr.text)
        if (!completed && rootOutput.denied(completed)) {
            onRootDenied()
        }
        if (rootOutput.denied(completed)) {
            RootLog.warn("Root command outcome=denied code=ROOT_REQUIRED")
            return Result.failed("ROOT_REQUIRED")
        }
        val result = Result(
            exitCode = if (completed) runCatching { process.exitValue() }.getOrDefault(-1) else -2,
            stdout = stdout.text,
            stderr = rootOutput.stderr,
            timedOut = !completed,
            truncated = stdout.truncated || stderr.truncated,
            errorCode = if (!inputWritten) "ROOT_INPUT_FAILED" else "",
            rootGranted = rootOutput.granted,
        )
        RootLog.debug(
            "Root command outcome=${if (result.ok) "completed" else "failed"} " +
                "exit=${result.exitCode} timeout=${result.timedOut} " +
                "output_chars=${result.stdout.length + result.stderr.length} " +
                "truncated=${result.truncated}",
        )
        return result
        } finally {
            activeProcesses.remove(process)
            terminate(process)
        }
    }

    private fun startReader(stream: InputStream, sink: Sink): Thread =
        Thread {
            stream.use { input ->
                val buffer = ByteArray(8 * 1024)
                try {
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, read)
                    }
                } catch (_: Exception) {
                    // A killed child closes the pipe; the sink already holds what arrived.
                } finally {
                    sink.finish()
                }
            }
        }.also { it.isDaemon = true; it.start() }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        activeProcesses.toList().forEach(::terminate)
        activeProcesses.clear()
    }

    private fun terminate(process: Process) {
        if (process.isAlive) {
            runCatching { process.destroy() }
            runCatching { process.waitFor(250L, TimeUnit.MILLISECONDS) }
        }
        if (process.isAlive) runCatching { process.destroyForcibly() }
        runCatching { process.outputStream.close() }
        // Closing the pipes unblocks reader threads; they keep whatever was read before the error.
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
    }

    private class Sink(private val limit: Int) {
        private val buffer = ByteArrayOutputStream(limit.coerceAtMost(32 * 1024))
        private var truncated = false
        private var finished = false

        @Synchronized
        fun write(bytes: ByteArray, count: Int) {
            val remaining = limit - buffer.size()
            if (remaining > 0) buffer.write(bytes, 0, count.coerceAtMost(remaining))
            if (count > remaining) truncated = true
        }

        @Synchronized
        fun finish() {
            finished = true
        }

        @Synchronized
        fun snapshot(): BoundedOutput {
            val partial = buffer.toString(StandardCharsets.UTF_8.name())
            return BoundedOutput(text = partial, truncated = truncated)
        }
    }

    data class Result(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val timedOut: Boolean,
        val truncated: Boolean,
        val errorCode: String = "",
        val rootGranted: Boolean = false,
    ) {
        val ok: Boolean get() = exitCode == 0 && !timedOut && errorCode.isBlank()

        companion object {
            fun failed(code: String): Result = Result(
                exitCode = -1,
                stdout = "",
                stderr = "",
                timedOut = false,
                truncated = false,
                errorCode = code,
            )
        }
    }

    private data class BoundedOutput(
        val text: String,
        val truncated: Boolean,
    ) {
        companion object {
            val EMPTY = BoundedOutput("", truncated = false)
        }
    }

    private companion object {
        const val TAG = "FreefallRoot"
        const val DEFAULT_TIMEOUT_MS = 8_000L
        const val MAX_TIMEOUT_MS = 30_000L
        const val DEFAULT_MAX_OUTPUT_BYTES = 256 * 1024
        const val MAX_MAX_OUTPUT_BYTES = 2 * 1024 * 1024
        const val READER_JOIN_TIMEOUT_MS = 700L
    }
}
