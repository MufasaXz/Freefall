package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.BluControl
import dev.mufasaxz.freefall.muse.core.link.*
import dev.mufasaxz.freefall.muse.core.muse.MusePairingRecord
import dev.mufasaxz.freefall.muse.core.pairing.PairingCheck
import dev.mufasaxz.freefall.muse.core.pairing.PairingFile
import dev.mufasaxz.freefall.muse.link.*
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** A paired gadget connection, never an inbound remote-control service. */
internal class MuseLink(private val sky: Sky) {
    private val store = PairingStore(sky)
    private val prefs = sky.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runner: Job? = null
    @Volatile private var connection: GadgetConnection? = null
    @Volatile private var epoch = 0L
    private var lease: CoroutineScope? = null
    private var cooldown: Job? = null
    private var pending: MuseConversation.Speech? = null
    private val gate = Any()
    private val live = MutableStateFlow<MuseConversation?>(null)
    val state = MutableStateFlow("Offline")
    val paired
        get() = store.paired.value

    val preferred
        get() = paired && prefs.getBoolean("museFirst", true)

    val ready
        get() = preferred && live.value != null

    val controls
        get() = prefs.getBoolean("museControls", false)

    val generation
        get() = epoch

    private var quotaShown = false

    fun limited(version: Long?) =
        state.value == "Rate limited" && (epoch == version || epoch - 1 == version)

    fun setPreferred(enabled: Boolean) {
        prefs.edit().putBoolean("museFirst", enabled).apply()
        sync()
    }

    fun shareControls(enabled: Boolean) {
        prefs.edit().putBoolean("museControls", enabled).apply()
        activate(connection)
    }

    fun save(record: MusePairingRecord): Boolean =
        synchronized(gate) {
            if (!sky.unlocked || paired || !store.saveNew(record)) return false
            prefs
                .edit()
                .putBoolean("museFirst", true)
                .remove("museControls")
                .putString("museThread", UUID.randomUUID().toString())
                .apply()
            true
        }

    suspend fun importPairing(read: () -> InputStream?): String =
        withContext(Dispatchers.IO) {
            try {
                val bytes =
                    read()?.use { bounded(it) }
                        ?: return@withContext "Choose a valid Muse pairing file or QR."
                val value =
                    try {
                        PairingFile.parse(bytes)
                    } finally {
                        bytes.fill(0)
                    }
                val record =
                    (value as? PairingFile.Result.Ok)?.record
                        ?: return@withContext "That isn’t a Muse pairing. Check the file or QR."
                if (!sky.unlocked || paired) return@withContext "Pairing cancelled."
                val result = PairingCheck.verify(record, "1.0", OkHttpMuseHttp())
                ensureActive()
                when {
                    result is PairingCheck.Result.Ok && save(result.record) -> "Connecting…"
                    result is PairingCheck.Result.Ok -> "Can’t save this pairing."
                    result.rotated != null && save(requireNotNull(result.rotated)) ->
                        "Checking refreshed pairing…"
                    result is PairingCheck.Result.NoNetwork ->
                        "Check your connection and try again."
                    else -> "Muse couldn’t verify this pairing. Try a new one."
                }
            } catch (_: Exception) {
                ensureActive()
                "Couldn’t read this pairing. Try a new file or QR."
            }
        }

    fun forget() {
        stop()
        synchronized(gate) {
            store.clear()
            prefs.edit().remove("museThread").remove("museFirst").remove("museControls").apply()
        }
        sky.recent.clear()
        quotaShown = false
    }

    fun sync() {
        if (!preferred || !sky.unlocked) return stop()
        if (runner?.isActive == true || cooldown?.isActive == true) return
        val generation = ++epoch
        state.value = "Connecting…"
        runner =
            scope.launch(Dispatchers.IO) {
                try {
                    val record = store.load() ?: return@launch
                    ensureActive()
                    val link =
                        GadgetConnection(
                            record,
                            OkHttpMuseHttp(),
                            OkHttpSockets(),
                            "1.0",
                            onInvoke = { _, _ ->
                                LinkResult.error("Only local Freefall requests are accepted")
                            },
                            onState = { event ->
                                scope.launch stateUpdate@{
                                    if (generation != epoch) return@stateUpdate
                                    when (event) {
                                        LinkState.Connected -> activate(connection)
                                        is LinkState.Retrying -> deactivate("Reconnecting…")
                                        else -> state.value = "Connecting…"
                                    }
                                }
                            },
                            onRecordChanged = { rotated ->
                                synchronized(gate) {
                                    if (generation == epoch && paired) store.save(rotated)
                                }
                            },
                        )
                    synchronized(gate) {
                        if (epoch != generation) return@launch
                        connection = link
                    }
                    link.run()
                    withContext(Dispatchers.Main) {
                        if (generation == epoch) {
                            forget()
                            state.value = "Pair again"
                        }
                    }
                } catch (_: Exception) {
                    ensureActive()
                } finally {
                    withContext(NonCancellable + Dispatchers.Main) {
                        if (generation == epoch) deactivate("Offline")
                    }
                }
            }
    }

    private fun activate(link: GadgetConnection?) {
        val session = link?.session ?: return
        if (!session.isRegistered || !sky.unlocked || !preferred) return
        lease?.cancel()
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        lease = owner
        val id = prefs.getString("museThread", null)?.let(UUID::fromString) ?: UUID.randomUUID()
        val chat = MuseConversation(session, link.record.nodeId, id, owner, ::limit)
        live.value = chat
        BluControl.muse(
            { prompt ->
                if (chat !== live.value || !sky.unlocked || !preferred) null
                else {
                    val plan =
                        MuseConversation(
                            session,
                            link.record.nodeId,
                            UUID.randomUUID(),
                            owner,
                            ::limit,
                        )
                    plan.ask(prompt).takeIf { chat === live.value && sky.unlocked }
                }
            },
            controls,
        )
        state.value = "Connected"
        sky.update()
    }

    private fun limit() {
        scope.launch {
            if (!ready) return@launch
            if (!quotaShown) {
                quotaShown = true
                dev.mufasaxz.freefall.control.CloudVoice.quotaNotice?.invoke(
                    "Muse is rate limited. I’ll use the next available service."
                )
            }
            stop()
            state.value = "Rate limited"
            cooldown =
                scope.launch {
                    delay(60_000)
                    cooldown = null
                    if (sky.ui != null || sky.session?.listening == true) sync()
                }
        }
    }

    private fun deactivate(note: String) {
        live.value = null
        pending = null
        lease?.cancel()
        lease = null
        if (BluControl.museReady) BluControl.muse(null)
        state.value = note
        sky.update()
    }

    private var idleCheck: Job? = null

    fun stopWhenIdle() {
        if (idleCheck?.isActive == true || runner == null) return
        idleCheck =
            scope.launch {
                delay(600)
                while (sky.ui == null && sky.session?.listening != true && sky.unlocked) {
                    if (android.os.Build.VERSION.SDK_INT >= 31 && BluControl.floating) return@launch
                    if (
                        !sky.engine.working &&
                            (android.os.Build.VERSION.SDK_INT < 31 || !BluControl.busy)
                    ) {
                        stop()
                        return@launch
                    }
                    delay(1000)
                }
            }
    }

    fun stop() {
        cooldown?.cancel()
        cooldown = null
        if (runner == null && lease == null) return
        synchronized(gate) {
            epoch++
            connection = null
        }
        runner?.cancel()
        runner = null
        deactivate(if (preferred) "Offline" else "Paused")
    }

    private suspend fun current(): MuseConversation? {
        if (!preferred || !sky.unlocked) return null
        return live.value ?: withTimeoutOrNull(850L) { live.first { it != null } }
    }

    suspend fun hear(pcm: ShortArray): String? {
        val client = current() ?: return null
        val result = withContext(Dispatchers.IO) { client.hear(pcm) } ?: return null
        return withContext(Dispatchers.Main) {
            if (client !== live.value || !sky.unlocked) return@withContext null
            pending?.answer?.cancel()
            pending = result
            scope.launch {
                delay(3000)
                if (pending === result) {
                    pending = null
                    result.answer.cancel()
                }
            }
            result.transcript
        }
    }

    suspend fun interpret(prompt: String): String? {
        val client = current() ?: return null
        val link = connection ?: return null
        val session = link.session ?: return null
        val owner = lease ?: return null
        val result =
            withContext(Dispatchers.IO) {
                MuseConversation(session, link.record.nodeId, UUID.randomUUID(), owner, ::limit)
                    .ask(prompt)
            }
        return result.takeIf { client === live.value && sky.unlocked }
    }

    suspend fun answer(text: String, spoken: Boolean): String? {
        val client = current() ?: return null
        val earlier = pending
        pending = null
        val words = earlier?.transcript?.let { Commands.tapRequest(it, sky.wake) }
        val reply =
            if (
                spoken &&
                    words != null &&
                    ChatIntent.words(words)
                        .trimEnd('.', '!', '?')
                        .equals(ChatIntent.words(text).trimEnd('.', '!', '?'), true)
            ) {
                try {
                    earlier.answer.await()
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    null
                }
            } else {
                earlier?.answer?.cancel()
                withContext(Dispatchers.IO) { client.ask(text) }
            }
        return reply?.takeIf { sky.unlocked && client === live.value }
    }

    companion object {
        internal fun bounded(input: InputStream): ByteArray? {
            val buffer = ByteArray(PairingFile.MAX_BYTES + 1)
            var size = 0
            try {
                while (size < buffer.size) {
                    val read = input.read(buffer, size, buffer.size - size)
                    if (read <= 0) break
                    size += read
                }
                return if (size in 1..PairingFile.MAX_BYTES) buffer.copyOf(size) else null
            } finally {
                buffer.fill(0)
            }
        }
    }
}
