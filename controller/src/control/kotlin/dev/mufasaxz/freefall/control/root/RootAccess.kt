package dev.mufasaxz.freefall.control.root

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

enum class RootAccessStatus { UNKNOWN, UNAVAILABLE, NOT_GRANTED, GRANTED, DENIED, TIMED_OUT }

data class RootAccessState(
    val status: RootAccessStatus = RootAccessStatus.UNKNOWN,
    val suPresent: Boolean = false,
    val isChecking: Boolean = false,
) {
    val isGranted: Boolean get() = status == RootAccessStatus.GRANTED
}

/**
 * Root probing owned by the app process. Reading the state never runs su or shows a prompt.
 *
 * Ported from the harness the same way Freefall's other capabilities are: the app asks once
 * when su exists, remembers a grant, and only re-asks after an explicit request or a grant
 * that later went missing.
 */
object RootAccess {
    private const val PREFERENCES = "root_access"
    private const val AUTOMATIC_REQUEST_ATTEMPTED = "automatic_request_attempted"
    private const val LAST_GRANTED = "last_granted"
    private const val RETRY_COOLDOWN_MS = 5_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(RootAccessState())
    val state: StateFlow<RootAccessState> = mutableState.asStateFlow()
    val isGranted: Boolean get() = mutableState.value.isGranted
    private var preferences: SharedPreferences? = null
    private var probeJob: Job? = null
    @Volatile
    private var lastAutoRetryAtElapsedMs: Long = 0L

    fun initialize(context: Context) {
        synchronized(this) {
            if (preferences != null) return
            preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        }
        refresh(context)
    }

    /** Asks root the first time su is found; after a denial only an explicit request asks again. */
    fun refresh(context: Context): Job = startProbe(context, explicit = false)

    fun request(context: Context): Job = startProbe(context, explicit = true)

    /** Runs the script in the global mount namespace when the root implementation supports -mm. */
    fun command(script: String): List<String> = listOf("su", "-mm", "-c", script)

    fun processBuilder(script: String): ProcessBuilder = ProcessBuilder(command(script))

    /**
     * Waits for an in-flight probe. If a grant was remembered but this boot has not answered yet
     * (for example a temporary root that is still starting), retries once after a cooldown.
     */
    fun awaitOrRetryIfPreviouslyGranted(context: Context, maxWaitMs: Long = 3_000L) {
        if (isGranted) return
        val prefs = preferences ?: context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .also { preferences = it }
        val activeJob = synchronized(this) {
            val currentJob = probeJob?.takeIf { it.isActive }
            if (currentJob != null) {
                currentJob
            } else {
                val status = mutableState.value.status
                val wasGranted = prefs.getBoolean(LAST_GRANTED, false)
                val now = SystemClock.elapsedRealtime()
                if (shouldAutoRetryOnUse(status, wasGranted, now - lastAutoRetryAtElapsedMs)) {
                    lastAutoRetryAtElapsedMs = now
                    startProbe(context, explicit = false)
                } else {
                    null
                }
            }
        }
        if (activeJob != null) {
            runBlocking {
                withTimeoutOrNull(maxWaitMs.coerceAtLeast(200L)) {
                    activeJob.join()
                }
            }
        }
    }

    /** Only called by the executor after su refused; an ordinary command failure is not a denial. */
    fun markDenied() {
        preferences?.edit()?.putBoolean(LAST_GRANTED, false)?.apply()
        mutableState.value = mutableState.value.copy(status = RootAccessStatus.DENIED)
    }

    private fun startProbe(context: Context, explicit: Boolean): Job = synchronized(this) {
        probeJob?.takeIf { it.isActive }?.let { return@synchronized it }
        val prefs = preferences ?: context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .also { preferences = it }
        mutableState.value = mutableState.value.copy(isChecking = true)
        scope.launch {
            try {
                val attempted = prefs.getBoolean(AUTOMATIC_REQUEST_ATTEMPTED, false)
                val wasGranted = prefs.getBoolean(LAST_GRANTED, false)
                val present = suExists()
                // A hidden su binary (KernelSU) is still tried once it has been granted before.
                if (!present && !explicit && !wasGranted) {
                    mutableState.value = RootAccessState(RootAccessStatus.UNAVAILABLE)
                    return@launch
                }
                if (!shouldRequestRoot(explicit, attempted, wasGranted)) {
                    mutableState.value = mutableState.value.copy(
                        status = if (mutableState.value.status == RootAccessStatus.UNKNOWN) {
                            RootAccessStatus.NOT_GRANTED
                        } else {
                            mutableState.value.status
                        },
                        suPresent = present,
                    )
                    return@launch
                }
                // Remember the attempt first, so a process killed on the prompt does not ask again.
                if (!prefs.edit().putBoolean(AUTOMATIC_REQUEST_ATTEMPTED, true).commit()) {
                    mutableState.value = RootAccessState(RootAccessStatus.NOT_GRANTED, suPresent = present)
                    RootLog.warn("Root access probe outcome=preferences_unavailable")
                    return@launch
                }
                val result = runInterruptible {
                    BoundedRootCommandExecutor(
                        rootAvailable = { true },
                        onRootDenied = {},
                    ).use {
                        it.execute("id -u", timeoutMillis = 30_000L, maxOutputBytes = 256)
                    }
                }
                val (status, nextLastGranted) = classifyRootProbeOutcome(
                    wasGranted = wasGranted,
                    result = result,
                )
                if (nextLastGranted != wasGranted) {
                    prefs.edit().putBoolean(LAST_GRANTED, nextLastGranted).apply()
                }
                if (status != RootAccessStatus.GRANTED) {
                    RootLog.warn(
                        "Root access probe outcome=${status.name.lowercase()} " +
                            "suPresent=$present exit=${result.exitCode} err=${result.errorCode.ifBlank { "none" }}",
                    )
                }
                mutableState.value = RootAccessState(
                    status = status,
                    suPresent = present || status == RootAccessStatus.GRANTED,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                RootLog.warn("Root access probe failed type=${error.javaClass.simpleName}")
                mutableState.value = RootAccessState(
                    status = if (mutableState.value.isGranted) RootAccessStatus.GRANTED else RootAccessStatus.UNAVAILABLE,
                    suPresent = mutableState.value.suPresent,
                )
            } finally {
                mutableState.value = mutableState.value.copy(isChecking = false)
            }
        }.also { probeJob = it }
    }

    private fun suExists(): Boolean = System.getenv("PATH").orEmpty()
        .split(File.pathSeparatorChar)
        .filter(String::isNotBlank)
        .any { path -> File(path, "su").let { it.isFile && it.canExecute() } }
}

internal fun shouldRequestRoot(explicit: Boolean, attempted: Boolean, wasGranted: Boolean): Boolean =
    explicit || !attempted || wasGranted

internal fun shouldAutoRetryOnUse(
    status: RootAccessStatus,
    wasGranted: Boolean,
    elapsedSinceLastRetryMs: Long,
    cooldownMs: Long = 5_000L,
): Boolean = wasGranted &&
    status != RootAccessStatus.GRANTED &&
    status != RootAccessStatus.DENIED &&
    elapsedSinceLastRetryMs >= cooldownMs

internal fun classifyRootProbeOutcome(
    wasGranted: Boolean,
    result: BoundedRootCommandExecutor.Result,
): Pair<RootAccessStatus, Boolean> {
    val granted = result.ok && result.stdout.trim() == "0"
    if (granted) return RootAccessStatus.GRANTED to true
    val status = when {
        result.errorCode == "ROOT_UNAVAILABLE" -> RootAccessStatus.UNAVAILABLE
        result.timedOut -> RootAccessStatus.TIMED_OUT
        result.errorCode == "ROOT_INPUT_FAILED" || result.errorCode == "ROOT_OUTPUT_FAILED" -> RootAccessStatus.UNAVAILABLE
        result.rootGranted -> RootAccessStatus.UNAVAILABLE
        else -> RootAccessStatus.DENIED
    }
    // Temporary outages keep the remembered grant; only a confirmed denial clears it.
    val keepLastGranted = wasGranted && status != RootAccessStatus.DENIED
    return status to keepLastGranted
}
