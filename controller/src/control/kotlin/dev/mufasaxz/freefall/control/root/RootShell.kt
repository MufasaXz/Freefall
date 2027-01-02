package dev.mufasaxz.freefall.control.root

import android.content.Context

/** Outcome of one user-approved root command. */
data class RootRun(
    val ok: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean,
    val truncated: Boolean,
    val code: String,
) {
    val denied: Boolean get() = code == "ROOT_REQUIRED"
}

/**
 * The single entry point for running a root command on this phone. Every command is bounded,
 * timed, and expected to have been confirmed by the user in the agent's approval strip.
 */
object RootShell {
    private const val DEFAULT_TIMEOUT_MS = 12_000L
    private const val MAX_OUTPUT_BYTES = 64 * 1024

    fun status(): RootAccessState = RootAccess.state.value

    fun ensure(context: Context): RootAccessState {
        RootAccess.initialize(context)
        RootAccess.awaitOrRetryIfPreviouslyGranted(context, maxWaitMs = 1_500L)
        return RootAccess.state.value
    }

    fun request(context: Context) {
        RootAccess.initialize(context)
        RootAccess.request(context)
    }

    fun execute(context: Context, command: String, timeoutMillis: Long = DEFAULT_TIMEOUT_MS): RootRun {
        val problem = rootCommandProblem(command)
        if (problem != null) return failed(problem, code = "ROOT_COMMAND_REFUSED")
        val state = ensure(context)
        if (!state.isGranted) {
            val code = when (state.status) {
                RootAccessStatus.GRANTED -> ""
                RootAccessStatus.UNAVAILABLE -> "ROOT_UNAVAILABLE"
                RootAccessStatus.TIMED_OUT -> "ROOT_TIMED_OUT"
                else -> "ROOT_REQUIRED"
            }
            return failed("Root access is not granted.", code = code.ifBlank { "ROOT_REQUIRED" })
        }
        val result = runCatching {
            BoundedRootCommandExecutor().use {
                it.execute(
                    command = command.trim(),
                    timeoutMillis = timeoutMillis.coerceIn(500L, 30_000L),
                    maxOutputBytes = MAX_OUTPUT_BYTES,
                )
            }
        }.getOrElse {
            return failed("Root command could not start.", code = "ROOT_UNAVAILABLE")
        }
        return RootRun(
            ok = result.ok,
            exitCode = result.exitCode,
            stdout = result.stdout,
            stderr = result.stderr,
            timedOut = result.timedOut,
            truncated = result.truncated,
            code = result.errorCode,
        )
    }

    /** Runs the command on a worker and reports on a background thread; the caller posts to main. */
    fun executeAsync(
        context: Context,
        command: String,
        executor: java.util.concurrent.Executor,
        onResult: (RootRun) -> Unit,
    ) {
        executor.execute {
            val result = execute(context, command)
            onResult(result)
        }
    }

    private fun failed(message: String, code: String): RootRun = RootRun(
        ok = false,
        exitCode = -1,
        stdout = "",
        stderr = message,
        timedOut = false,
        truncated = false,
        code = code,
    )

    /** Used by tests and callers that want a quick summary without parsing fields. */
    internal fun summarize(result: RootRun, limit: Int = 600): String {
        val body = result.stdout.trim().ifEmpty { result.stderr.trim() }
        val clipped = if (body.length > limit) body.take(limit) + "…" else body
        return when {
            result.code == "ROOT_COMMAND_REFUSED" -> result.stderr
            result.code == "ROOT_REQUIRED" -> "Root access was denied."
            result.code == "ROOT_UNAVAILABLE" -> "Root access is unavailable on this phone."
            result.code == "ROOT_TIMED_OUT" -> "Root access did not answer in time."
            result.timedOut -> "The root command timed out."
            result.ok -> if (clipped.isEmpty()) "Root command finished." else clipped
            else -> "Root command failed (exit ${result.exitCode})${if (clipped.isEmpty()) "." else ": $clipped"}"
        }
    }
}

