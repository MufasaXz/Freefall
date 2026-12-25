package dev.mufasaxz.freefall

import android.content.*
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.io.*
import java.net.*
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.*
import javax.net.ssl.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject

/** How long a dropped phone keeps its place. */
private const val WINDOW = 10 * 60 * 1000L

private const val MAX_FILE = 8 * 1024 * 1024

private fun bytes(s: String) = Base64.getDecoder().decode(s)

private fun encoded(b: ByteArray) = Base64.getEncoder().encodeToString(b)

private fun packet(type: String, value: String) =
    JSONObject().put("type", type).put("value", value).toString()

private fun token() = UUID.randomUUID().toString()

// The QR carries a pinned public certificate and a short-lived, single-use invitation.
// No client accepts an untrusted certificate, even on a private hotspot.
internal fun hostContext(): Pair<SSLContext, String> {
    // Scope both the TLS identity and the QR pin to this invitation. Android's
    // TLS provider cannot use the digest-restricted key from older builds.
    val credential = HeldCertificate.Builder().ecdsa256().commonName("Freefall").build()
    val keys = HandshakeCertificates.Builder().heldCertificate(credential).build()
    return keys.sslContext() to encoded(credential.certificate.encoded)
}

internal fun clientContext(cert: String): SSLContext {
    val pinned =
        CertificateFactory.getInstance("X.509").generateCertificate(bytes(cert).inputStream())
    val store =
        KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("host", pinned)
        }
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(store)
    return SSLContext.getInstance("TLS").apply { init(null, factory.trustManagers, null) }
}

class Mesh(private val session: Session, private val sky: Sky) {
    class Link(
        val id: String,
        val transport: String,
        val send: (String) -> Unit,
        val stop: () -> Unit,
    ) {
        internal var slot = 0
        internal val lease = token()
    }

    /** Slots belong to authenticated links, never to a mutable display name. */
    internal fun alias(link: Link): String {
        if (link.slot == 0) {
            val reserved = peers.values.map { it.slot }
            link.slot = (2..3).firstOrNull { it !in reserved } ?: return ""
        }
        return if (link.slot == 1) "Main Phone" else "Phone ${link.slot}"
    }

    internal fun aliases() = peers.entries.associate { alias(it.value) to it.key }

    /** True when words such as “main phone” or this phone's own name mean this phone. */
    internal fun isSelf(value: String): Boolean {
        if (peers.isEmpty()) return false
        val key =
            Commands.clean(value)
                .removePrefix("my ")
                .removePrefix("the ")
                .replace("phone two", "phone 2")
                .replace("phone three", "phone 3")
                .replace("main device", "main phone")
        if (key == Commands.clean(sky.name)) return true
        return key == (if (localSlot == 1) "main phone" else "phone $localSlot")
    }

    /** Shows a request from another phone. False when there is nowhere to show it. */
    internal fun approve(
        link: Link,
        title: String,
        body: String,
        reject: () -> Unit,
        accept: () -> Unit,
    ): Boolean {
        val ui = sky.ui
        if (ui != null) {
            ui.confirmPhone(link, title, body, reject, accept)
            return true
        }
        val screen = sky.screen ?: return false
        screen.confirm(title, body, accept, reject)
        return true
    }

    internal val search by lazy { PhoneFiles(sky, this, scope) }

    internal fun identify(value: String): String? = PhoneTask.peerName(value, peers.keys, aliases())

    internal fun rename(link: Link, input: String): Boolean {
        val name = Commands.device(input)
        val old = peers.entries.singleOrNull { it.value === link }?.key ?: return false
        if (
            !sky.unlocked ||
                name.isBlank() ||
                name != input.trim() ||
                name.equals(sky.name, true) ||
                peers.keys.any { it != old && it.equals(name, true) } ||
                PhoneTask.reserved(name) && !name.equals(alias(link), true)
        )
            return false
        val updated = peers.map { (key, value) -> (if (key == old) name else key) to value }
        sky.engine.dropPhone(link)
        sky.ui?.dismissPhone(link)
        partial.remove(old)
        peers.clear()
        peers.putAll(updated)
        val history = sky.prefs.getStringSet("known", emptySet()).orEmpty() - old
        sky.prefs.edit().putStringSet("known", (peers.keys + history).take(2).toSet()).apply()
        update("Renamed $old to $name")
        return true
    }

    val peers = linkedMapOf<String, Link>()
    private val scope = session.scope
    private var server: SSLServerSocket? = null
    private var nonce = ""
    private var hosting = false
    private var nearbyClient: ConnectionsClient? = null
    private val pending = mutableMapOf<String, String>()
    private val partial = mutableMapOf<String, Pair<String, ByteArrayOutputStream>>()
    @Volatile private var attempt = 0
    private val contenders = mutableSetOf<SSLSocket>()
    @Volatile private var connectingSocket: SSLSocket? = null
    private var requested: String? = null
    private var timer: Job? = null
    private var lifecycle: ConnectionLifecycleCallback? = null
    // The unabridged endpoint name is checked against the user's selection before pairing.
    private val endpoints = linkedMapOf<String, String>()
    val found: Map<String, String>
        get() = endpoints.mapValues { PeerIntroduction.parse(it.value).name }

    enum class Mode {
        IDLE,
        WIFI_HOST,
        WIFI_JOIN,
        ADVERTISING,
        DISCOVERING,
    }

    var mode = Mode.IDLE
        private set

    var pairingStatus = ""
        private set

    var invite: String? = null
        private set

    var nickname: String? = null
        private set

    val canJoin
        get() = peers.size < 2

    val canHost
        get() = peers.size < 2

    private var localSlot = 1

    private fun introduction(name: String) =
        if (peers.isEmpty()) name else PeerIntroduction(name, localSlot, nextSlot()).encode()

    internal fun nextSlot(): Int {
        // A client can invite a third phone without losing its Main Phone link.
        val used =
            peers.values.map {
                alias(it)
                it.slot
            }
        return listOf(2, 3, 1).firstOrNull { it != localSlot && it !in used } ?: 0
    }

    val connecting
        get() = requested != null || pending.isNotEmpty()

    @Suppress("DEPRECATION")
    private val awake by lazy {
        sky.getSystemService(android.net.wifi.WifiManager::class.java)
            ?.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "freefall:phones")
            ?.apply { setReferenceCounted(false) }
    }

    /** Wi-Fi power saving is the usual cause of a paired phone dropping out. */
    private fun holdWifi(on: Boolean) {
        runCatching { if (on) awake?.acquire() else if (awake?.isHeld == true) awake?.release() }
    }

    private fun refresh() {
        holdWifi(peers.values.any { it.transport == "Wi-Fi" })
        if (sky.session === session) {
            session.notification()
            sky.ui?.devicesChanged()
        }
    }

    private fun update(message: String) {
        pairingStatus = message
        refresh()
    }

    private fun current(version: Int) =
        version == attempt && scope.isActive && sky.session === session

    /** Tear down invitations and incomplete handshakes. Existing links have their own lifetime. */
    fun cancelPairing(message: String = "", notify: Boolean = true) {
        attempt++
        sky.ui?.dismissPhone(null)
        timer?.cancel()
        timer = null
        nonce = ""
        invite = null
        val oldServer = server
        server = null
        val losing = contenders.toList()
        contenders.clear()
        if (losing.isNotEmpty())
            scope.launch(Dispatchers.IO) {
                losing.forEach { socket -> runCatching { socket.close() } }
            }
        val socket = connectingSocket
        connectingSocket = null
        runCatching { oldServer?.close() }
        runCatching { socket?.close() }
        val api = nearbyClient
        if (api != null) {
            if (mode == Mode.DISCOVERING) runCatching { api.stopDiscovery() }
            if (mode == Mode.ADVERTISING) runCatching { api.stopAdvertising() }
            pending.keys.toList().forEach { id -> runCatching { api.rejectConnection(id) } }
            requested?.let { id ->
                if (peers.values.none { it.id == id })
                    runCatching { api.disconnectFromEndpoint(id) }
            }
        }
        requested = null
        pending.clear()
        endpoints.clear()
        lifecycle = null
        if (peers.isEmpty()) {
            hosting = false
            localSlot = 1
            nickname = null
        }
        mode = Mode.IDLE
        pairingStatus = message
        if (notify) refresh()
    }

    private fun start(next: Mode, message: String): Int {
        cancelPairing(notify = false)
        hosting = next == Mode.WIFI_HOST || next == Mode.ADVERTISING
        mode = next
        update(message)
        return attempt
    }

    private fun timeout(version: Int, millis: Long, message: String) {
        timer?.cancel()
        timer =
            scope.launch {
                delay(millis)
                if (current(version)) cancelPairing(message)
            }
    }

    private fun localNetworks(): List<android.net.Network> {
        val cm = sky.getSystemService(android.net.ConnectivityManager::class.java)
        return cm.allNetworks.filter { network ->
            cm.getNetworkCapabilities(network)?.let {
                it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                    it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
            } == true
        }
    }

    private fun localAddresses(): List<String> {
        val cm = sky.getSystemService(android.net.ConnectivityManager::class.java)
        val wifi =
            localNetworks()
                .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }
                .map { it.address }
        // Hotspot interfaces need not appear in ConnectivityManager's list of default networks.
        val interfaces =
            NetworkInterface.getNetworkInterfaces()
                .toList()
                .filter {
                    it.isUp &&
                        !it.isLoopback &&
                        !it.name.startsWith("rmnet") &&
                        !it.name.startsWith("tun")
                }
                .flatMap { it.inetAddresses.toList() }
        return (wifi + interfaces)
            .mapNotNull { it.hostAddress }
            .filter(Commands::validInviteHost)
            .distinct()
            .take(5)
    }

    fun host() {
        if (!canHost) return update("Disconnect a phone before adding another.")
        val version = start(Mode.WIFI_HOST, "Creating a private pairing code…")
        scope.launch {
            try {
                val (ssl, cert, ips) =
                    withContext(Dispatchers.IO) {
                        val keys = hostContext()
                        Triple(keys.first, keys.second, localAddresses())
                    }
                if (!current(version)) return@launch
                if (ips.isEmpty())
                    return@launch cancelPairing(
                        "Connect to Wi-Fi or turn on a hotspot and try again."
                    )
                val listener =
                    withContext(Dispatchers.IO) {
                        ssl.serverSocketFactory.createServerSocket(0, 3) as SSLServerSocket
                    }
                if (!current(version) || !sky.unlocked) {
                    listener.close()
                    return@launch
                }
                server = listener
                nonce = token()
                val local = introduction(sky.name)
                invite =
                    PairCode(ips, listener.localPort, cert, nonce, listOf(sky.name) + peers.keys)
                        .encode()
                update("Use the other phone to scan this code within two minutes.")
                timeout(version, 120000, "Code expired. Show a new code to try again.")
                withContext(Dispatchers.IO) {
                    while (isActive && version == attempt && !listener.isClosed) {
                        val socket = listener.accept() as SSLSocket
                        if (!Commands.validInviteHost(socket.inetAddress.hostAddress.orEmpty()))
                            socket.close()
                        else
                            scope.launch(Dispatchers.IO) {
                                runCatching { connect(socket, null, version, local) }
                            }
                    }
                }
            } catch (e: Exception) {
                if (current(version))
                    cancelPairing("Couldn’t host on this network. Try a hotspot or Nearby.")
            }
        }
    }

    fun join(raw: String) {
        if (!canJoin) return update("Disconnect before joining another phone.")
        val data =
            PairCode.parse(raw)
                ?: return cancelPairing("This isn’t a Freefall pairing code. Scan a new code.")
        val version = start(Mode.WIFI_JOIN, "Connecting over local Wi-Fi…")
        val chosen = introduction(pairName(sky.name, data.used))
        scope.launch(Dispatchers.IO) {
            val ssl = runCatching { clientContext(data.certificate) }.getOrNull()
            if (ssl == null) {
                withContext(Dispatchers.Main) {
                    if (current(version)) cancelPairing("Invalid pairing code. Show a new one.")
                }
                return@launch
            }
            val wifi = runCatching { localNetworks().firstOrNull() }.getOrNull()
            // A hotspot may have no default Internet route. Race the pinned TLS
            // handshakes, staggered so a fast local connection needs only one socket.
            // Only the verified winner ever sees the single-use invitation.
            val routes =
                listOf(wifi, null).distinct().flatMap { network ->
                    data.addresses.map { network to it }
                }
            val reached = java.util.concurrent.atomic.AtomicBoolean()
            supervisorScope {
                routes
                    .mapIndexed { index, (network, ip) ->
                        launch {
                            delay(index * 115L)
                            if (!current(version) || reached.get()) return@launch
                            runCatching {
                                (ssl.socketFactory.createSocket() as SSLSocket).use { socket ->
                                    try {
                                        withContext(Dispatchers.Main) {
                                            check(
                                                current(version) &&
                                                    sky.unlocked &&
                                                    connectingSocket == null
                                            )
                                            contenders.add(socket)
                                        }
                                        network?.bindSocket(socket)
                                        socket.connect(InetSocketAddress(ip, data.port), 2200)
                                        socket.soTimeout = 3800
                                        socket.tcpNoDelay = true
                                        socket.startHandshake()
                                        if (!reached.compareAndSet(false, true)) return@use
                                        val others =
                                            withContext(Dispatchers.Main) {
                                                check(
                                                    current(version) &&
                                                        sky.unlocked &&
                                                        connectingSocket == null
                                                )
                                                connectingSocket = socket
                                                contenders.remove(socket)
                                                contenders.toList().also { contenders.clear() }
                                            }
                                        others.forEach { other -> runCatching { other.close() } }
                                        connect(socket, data.key, version, chosen)
                                    } finally {
                                        withContext(NonCancellable + Dispatchers.Main) {
                                            contenders.remove(socket)
                                            if (connectingSocket === socket) connectingSocket = null
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .joinAll()
            }
            withContext(Dispatchers.Main) {
                if (current(version))
                    cancelPairing(
                        if (reached.get())
                            "The code may have expired. Show a new code and scan again."
                        else
                            "Can’t reach the other phone. Join the same Wi-Fi or hotspot. Guest Wi-Fi may block pairing."
                    )
            }
        }
        timeout(
            version,
            11000,
            "Connection timed out. Check both phones are on the same Wi-Fi or hotspot.",
        )
    }

    private suspend fun connect(client: SSLSocket, key: String?, version: Int, localName: String) =
        client.use { socket ->
            socket.soTimeout = 8000
            socket.tcpNoDelay = true
            if (key == null) socket.startHandshake()
            val input = DataInputStream(socket.getInputStream().buffered())
            val output = DataOutputStream(socket.getOutputStream().buffered())
            if (key != null) {
                output.writeUTF(key)
                output.writeUTF(localName)
                output.flush()
            }
            val challenge = if (key == null) input.readUTF() else null
            val peer = input.readUTF()
            val id = token()
            val queue = Channel<String>(600)
            val link =
                Link(
                    id,
                    "Wi-Fi",
                    { check(queue.trySend(it).isSuccess) },
                    {
                        queue.close()
                        socket.close()
                    },
                )
            withContext(Dispatchers.Main) {
                require(sky.unlocked && current(version))
                if (challenge != null) require(nonce.isNotBlank() && nonce == challenge)
                else {
                    require(connectingSocket === socket)
                    connectingSocket = null
                }
                require(add(peer, link, localName))
            }
            if (key == null) {
                output.writeUTF(localName)
                output.flush()
                // Offer a way back in, so a brief Wi-Fi drop doesn't need a new code.
                scope.launch { returns.offer(link) }
            }
            pump(socket, input, output, queue, link)
        }

    private suspend fun pump(
        socket: SSLSocket,
        input: DataInputStream,
        output: DataOutputStream,
        queue: Channel<String>,
        link: Link,
    ) {
        try {
            socket.soTimeout = 30000
            val writer =
                scope.launch(Dispatchers.IO) {
                    try {
                        for (message in queue) {
                            output.writeUTF(message)
                            output.flush()
                        }
                    } catch (_: Exception) {
                        runCatching { socket.close() }
                    }
                }
            val heartbeat =
                scope.launch {
                    while (isActive) {
                        delay(5000)
                        queue.trySend("{}")
                    }
                }
            try {
                while (scope.isActive) {
                    val text = input.readUTF()
                    withContext(Dispatchers.Main) {
                        peers.entries
                            .firstOrNull { it.value === link }
                            ?.let { receive(it.key, text) }
                    }
                }
            } finally {
                writer.cancel()
                heartbeat.cancel()
            }
        } catch (_: IOException) {
            /* Closing either end ends the session link. */
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { remove(link.id, lost = true) }
        }
    }

    internal val returns = PhoneReturn()

    /** Keeps a paired Wi-Fi link's place while the network drops, for up to ten minutes. */
    internal inner class PhoneReturn {
        private inner class Seat(val token: String, val code: PairCode?, var link: Link) {
            var name = ""
            var slot = 0
            var local = 1
            var nickname: String? = null
            var review = false
            var lostAt = 0L
            var job: Job? = null
        }

        private val seats = mutableListOf<Seat>()
        private var door: SSLServerSocket? = null
        private var certificate = ""

        suspend fun offer(link: Link) {
            val code =
                runCatching {
                        withContext(Dispatchers.IO) {
                            val port = open().localPort
                            PairCode(localAddresses(), port, certificate, token(), emptyList())
                        }
                    }
                    .getOrNull() ?: return
            if (code.addresses.isEmpty() || link !in peers.values) return
            seats += Seat(code.key, null, link)
            runCatching { link.send(packet("resume", code.encode())) }
        }

        fun learn(link: Link, raw: String) {
            if (link.transport != "Wi-Fi" || seats.any { it.link === link }) return
            val code = PairCode.parse(raw) ?: return
            seats += Seat(code.key, code, link)
        }

        @Synchronized
        private fun open(): SSLServerSocket {
            door?.takeIf { !it.isClosed }?.let {
                return it
            }
            val (ssl, cert) = hostContext()
            certificate = cert
            val listener = ssl.serverSocketFactory.createServerSocket(0, 3) as SSLServerSocket
            door = listener
            scope.launch(Dispatchers.IO) {
                runCatching {
                    while (isActive && !listener.isClosed) {
                        val socket = listener.accept() as SSLSocket
                        if (!Commands.validInviteHost(socket.inetAddress.hostAddress.orEmpty()))
                            socket.close()
                        else scope.launch(Dispatchers.IO) { runCatching { welcome(socket) } }
                    }
                }
            }
            return listener
        }

        private suspend fun welcome(client: SSLSocket) =
            client.use { socket ->
                socket.soTimeout = 5000
                socket.tcpNoDelay = true
                socket.startHandshake()
                val input = DataInputStream(socket.getInputStream().buffered())
                val token = input.readUTF()
                val seat =
                    withContext(Dispatchers.Main) {
                        seats.firstOrNull { it.code == null && it.token == token }
                    } ?: return@use
                serve(socket, input, seat, true)
            }

        private suspend fun serve(
            socket: SSLSocket,
            input: DataInputStream,
            seat: Seat,
            host: Boolean,
        ) {
            val output = DataOutputStream(socket.getOutputStream().buffered())
            if (!host) {
                output.writeUTF(seat.token)
                output.flush()
                check(input.readUTF() == "ok")
            }
            val queue = Channel<String>(600)
            val link =
                Link(
                    token(),
                    "Wi-Fi",
                    { check(queue.trySend(it).isSuccess) },
                    {
                        queue.close()
                        socket.close()
                    },
                )
            val back =
                withContext(Dispatchers.Main) {
                    // This side may not have noticed the drop yet.
                    if (seat.link in peers.values) remove(seat.link.id, lost = true)
                    restore(seat, link)
                }
            check(back)
            if (host) {
                output.writeUTF("ok")
                output.flush()
            }
            pump(socket, input, output, queue, link)
        }

        private fun restore(seat: Seat, link: Link): Boolean {
            if (seat !in seats || peers.size >= 2 || !scope.isActive) return false
            if (seat.name in peers || peers.values.any { it.slot == seat.slot }) return false
            if (peers.isEmpty()) {
                localSlot = seat.local
                nickname = seat.nickname
            }
            link.slot = seat.slot
            seat.link = link
            seat.lostAt = 0
            peers[seat.name] = link
            if (seat.review) reviewOnly.add(link)
            if (sky.unlocked) sky.show("${seat.name} is back")
            update("Connected to ${seat.name}")
            return true
        }

        /** Returns true when this link has a way back. */
        fun lost(link: Link, name: String): Boolean {
            val seat = seats.firstOrNull { it.link === link } ?: return false
            seat.name = name
            seat.slot = link.slot
            seat.local = localSlot
            seat.nickname = nickname
            seat.review = link in reviewOnly
            seat.lostAt = android.os.SystemClock.elapsedRealtime()
            seat.job?.cancel()
            seat.job =
                scope.launch {
                    if (seat.code != null) launch { rejoin(seat, seat.code) }
                    delay(WINDOW)
                    if (seat.lostAt != 0L) seats.remove(seat)
                }
            return true
        }

        private suspend fun rejoin(seat: Seat, code: PairCode) {
            val ssl = runCatching { clientContext(code.certificate) }.getOrNull() ?: return
            var pause = 500L
            while (seat in seats && seat.lostAt != 0L) {
                delay(pause)
                pause = minOf(pause * 2, 8000L)
                withContext(Dispatchers.IO) {
                    val wifi = runCatching { localNetworks().firstOrNull() }.getOrNull()
                    for (network in listOf(wifi, null).distinct()) for (ip in code.addresses) {
                        if (seat.lostAt == 0L || seat !in seats) return@withContext
                        val socket = ssl.socketFactory.createSocket() as SSLSocket
                        val ready =
                            runCatching {
                                    network?.bindSocket(socket)
                                    socket.connect(InetSocketAddress(ip, code.port), 1800)
                                    socket.soTimeout = 5000
                                    socket.tcpNoDelay = true
                                    socket.startHandshake()
                                }
                                .isSuccess
                        if (!ready) {
                            runCatching { socket.close() }
                            continue
                        }
                        // The link outlives this search for it.
                        scope.launch(Dispatchers.IO) {
                            runCatching {
                                socket.use {
                                    serve(it, DataInputStream(it.getInputStream().buffered()), seat, false)
                                }
                            }
                        }
                        delay(2500)
                        if (seat.lostAt == 0L) return@withContext
                    }
                }
            }
        }

        fun forget(link: Link) {
            seats.filter { it.link === link }.forEach { it.job?.cancel() }
            seats.removeAll { it.link === link }
        }

        fun close() {
            seats.forEach { it.job?.cancel() }
            seats.clear()
            val listener = door
            door = null
            runCatching { listener?.close() }
        }
    }

    private fun add(raw: String, link: Link, localName: String): Boolean {
        val hello = PeerIntroduction.parse(raw)
        val remote = hello.name
        if (
            remote.isBlank() ||
                !sky.unlocked ||
                peers.size >= 2 ||
                peers.values.any { it.id == link.id }
        )
            return false
        if (peers.isEmpty() && hello.invited != 0) {
            // Either side can be the phone already connected to another device.
            localSlot = hello.invited
            link.slot = hello.owner
            val chosen =
                if (PhoneTask.reserved(sky.savedName)) {
                    if (localSlot == 1) "Main Phone" else "Phone $localSlot"
                } else sky.savedName
            nickname =
                if (localSlot == 1 && chosen == sky.savedName) null
                else pairName(chosen, listOf(remote))
        } else if (!hosting && peers.isEmpty()) {
            nickname = pairName(localName, listOf(remote))
            localSlot = if (nickname.equals("Phone 3", true)) 3 else 2
            link.slot = 1
        } else link.slot = nextSlot()
        if (link.slot == 0) return false
        val auto = alias(link)
        val name =
            pairName(
                if (PhoneTask.reserved(remote)) auto else remote,
                listOf(sky.name) + peers.keys,
            )
        peers[name] = link
        val history = sky.prefs.getStringSet("known", emptySet()).orEmpty()
        sky.prefs.edit().putStringSet("known", (peers.keys + history).take(2).toSet()).apply()
        cancelPairing("Connected to $name", notify = false)
        sky.show("Connected to $name")
        refresh()
        return true
    }

    private fun remove(id: String, lost: Boolean = false) {
        val name = peers.entries.firstOrNull { it.value.id == id }?.key ?: return
        val returning = lost && peers[name]?.let { returns.lost(it, name) } == true
        if (!returning) peers[name]?.let(returns::forget)
        peers[name]?.let {
            sky.engine.dropPhone(it)
            sky.ui?.dismissPhone(it)
            history.drop(it)
            files.drop(it)
            search.drop(it)
            quick.remove(it)
            reviewOnly.remove(it)
            outstanding.remove(it)
            received.remove(it)
            if (reviewing?.first === it) reviewing = null
        }
        partial.remove(name)
        peers.remove(name)?.let { if (it !== leaving) runCatching { it.stop() } }
        if (peers.isEmpty() && mode == Mode.IDLE) {
            nickname = null
            localSlot = 1
            hosting = false
        }
        val note = if (returning) "Reconnecting to $name…" else "$name disconnected"
        sky.show(note)
        update(note)
    }

    private var leaving: Link? = null

    fun disconnect(name: String) {
        val link = peers[name] ?: return
        // Say goodbye first, so the other phone doesn't try to come back.
        val told = runCatching { link.send(packet("bye", "")) }.isSuccess
        returns.forget(link)
        if (!told || link.transport != "Wi-Fi") return remove(link.id)
        leaving = link
        remove(link.id)
        leaving = null
        scope.launch {
            delay(300)
            runCatching { link.stop() }
        }
    }

    private fun nearby() =
        nearbyClient ?: Nearby.getConnectionsClient(sky).also { nearbyClient = it }

    private fun failNearby(version: Int) {
        if (current(version))
            cancelPairing(
                "Nearby couldn’t start. Check Bluetooth, Wi-Fi, Nearby permissions and Google Play services."
            )
    }

    private val serviceId get() = sky.packageName + ".v1"

    fun advertise() {
        if (!canHost) return update("Disconnect before adding another phone.")
        val version = start(Mode.ADVERTISING, "Making this phone visible…")
        val local = introduction(sky.name)
        val listener = connections(version, local)
        lifecycle = listener
        runCatching {
                nearby()
                    .startAdvertising(
                        local,
                        serviceId,
                        listener,
                        AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
                    )
                    .addOnSuccessListener {
                        if (current(version))
                            update(
                                "On the other phone, tap Scan for phones and choose ${sky.name}."
                            )
                    }
                    .addOnFailureListener { failNearby(version) }
                timeout(version, 120000, "Visibility ended. Make this phone visible again to pair.")
            }
            .onFailure { failNearby(version) }
    }

    fun discover() {
        if (!canJoin) return update("Disconnect before joining another phone.")
        val version = start(Mode.DISCOVERING, "Scanning for nearby phones…")
        runCatching {
                nearby()
                    .startDiscovery(
                        serviceId,
                        object : EndpointDiscoveryCallback() {
                            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
                                if (
                                    !current(version) ||
                                        info.serviceId != serviceId ||
                                        endpoints.size >= 12
                                )
                                    return
                                val name = PeerIntroduction.parse(info.endpointName).name
                                if (name.isBlank()) return
                                val first = endpoints.isEmpty()
                                endpoints[id] = info.endpointName
                                if (!connecting) {
                                    update("Choose the phone you want to connect to.")
                                    if (first && sky.unlocked) sky.ui?.localNotice("Found one!")
                                }
                            }

                            override fun onEndpointLost(id: String) {
                                // Disappearing from the scan list is expected during a connection.
                                if (!current(version)) return
                                if (id == requested) return
                                if (endpoints.remove(id) != null && !connecting)
                                    update(
                                        if (endpoints.isEmpty()) "Scanning for nearby phones…"
                                        else "Choose a phone."
                                    )
                            }
                        },
                        DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
                    )
                    .addOnFailureListener { failNearby(version) }
                timeout(
                    version,
                    60000,
                    "Scan finished. Make the other phone visible, then scan again.",
                )
            }
            .onFailure { failNearby(version) }
    }

    fun choose(id: String) {
        val name = PeerIntroduction.parse(endpoints[id] ?: return).name
        if (mode != Mode.DISCOVERING || connecting || !sky.unlocked) return
        val version = attempt
        requested = id
        val chosen = introduction(pairName(sky.name, listOf(name)))
        val listener = connections(version, chosen)
        lifecycle = listener
        timeout(version, 16000, "No response. Make both phones visible and scan again.")
        runCatching {
                // Start the handshake while the discovered endpoint is still live. Rebuilding
                // the device list or shutting down discovery first can delay the radio request.
                val api = nearby()
                api.requestConnection(chosen, id, listener).addOnFailureListener {
                    if (current(version) && pending.isEmpty())
                        cancelPairing("Couldn’t reach $name. Move closer and scan again.")
                }
                api.stopDiscovery()
                if (current(version) && pending.isEmpty()) update("Connecting to $name…")
            }
            .onFailure { failNearby(version) }
    }

    private fun connections(version: Int, localName: String) =
        object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
                val ui = sky.ui
                val name = PeerIntroduction.parse(info.endpointName).name
                val digits = info.authenticationDigits
                if (
                    !current(version) ||
                        !sky.unlocked ||
                        ui == null ||
                        digits.isNullOrBlank() ||
                        name.isBlank() ||
                        pending.isNotEmpty() ||
                        info.isIncomingConnection != hosting ||
                        (!hosting &&
                            (requested != id ||
                                endpoints[id]?.let { it != info.endpointName } == true))
                ) {
                    runCatching { nearby().rejectConnection(id) }
                    return
                }
                pending[id] = info.endpointName
                if (hosting) runCatching { nearby().stopAdvertising() }
                timeout(version, 45000, "Pairing timed out. Try again with both phones unlocked.")
                ui.confirmPhone(
                    null,
                    "Pair with $name?",
                    "Check that both phones show $digits.",
                    reject = {
                        if (current(version) && pending.containsKey(id))
                            cancelPairing("Pairing cancelled.")
                    },
                ) {
                    if (current(version) && pending[id] == info.endpointName && sky.unlocked) {
                        update("Waiting for $name to confirm…")
                        runCatching {
                                nearby().acceptConnection(id, payload).addOnFailureListener {
                                    if (current(version))
                                        cancelPairing("Pairing failed. Scan again.")
                                }
                            }
                            .onFailure { failNearby(version) }
                    }
                }
            }

            override fun onConnectionResult(id: String, result: ConnectionResolution) {
                if (!current(version)) return
                val name = pending.remove(id) ?: return
                if (!result.status.isSuccess || !sky.unlocked)
                    return cancelPairing("Pairing ended. Keep both phones unlocked and try again.")
                val link =
                    Link(
                        id,
                        "Nearby",
                        { msg ->
                            nearby()
                                .sendPayload(id, Payload.fromBytes(msg.toByteArray()))
                                .addOnFailureListener { sky.show("Transfer interrupted") }
                        },
                        { nearby().disconnectFromEndpoint(id) },
                    )
                if (!add(name, link, localName)) {
                    link.stop()
                    cancelPairing("Couldn’t add this phone. Disconnect and retry.")
                }
            }

            override fun onDisconnected(id: String) {
                if (current(version) && (id == requested || pending.containsKey(id)))
                    cancelPairing("The other phone disconnected.")
                else if (scope.isActive) remove(id)
            }
        }

    private val payload =
        object : PayloadCallback() {
            override fun onPayloadTransferUpdate(id: String, update: PayloadTransferUpdate) {}

            override fun onPayloadReceived(id: String, p: Payload) {
                val peer = peers.entries.firstOrNull { it.value.id == id }?.key ?: return
                receive(peer, p.asBytes()?.decodeToString() ?: return)
            }
        }

    private class TextRequest(val link: Link, val id: String, val received: (String) -> Unit)

    private var pendingText: TextRequest? = null

    internal fun requestText(peer: String, receive: (String) -> Unit) {
        val link = peers[peer] ?: return sky.show("That phone disconnected.")
        val request = TextRequest(link, token(), receive)
        pendingText = request
        send(peer, packet("askText", request.id))
        scope.launch {
            delay(90000)
            if (pendingText === request) {
                pendingText = null
                sky.show("The text request expired.")
            }
        }
    }

    // Grants and request identifiers belong to one live link. No address or phone name grants
    // access.
    private val quick = mutableSetOf<Link>()
    private val reviewOnly = mutableSetOf<Link>()

    internal fun permitsRoutine(link: Link) =
        link in peers.values &&
            link !in reviewOnly &&
            sky.unlocked &&
            !sky.reviews &&
            sky.prefs.contains("review")

    private val outstanding = mutableMapOf<Link, String>()
    private val received = mutableMapOf<Link, ArrayDeque<String>>()
    private var reviewing: Pair<Link, String>? = null

    internal var grantVersion = 0
        private set

    internal fun quickAllowed(link: Link) =
        !sky.reviews &&
            sky.unlocked &&
            (link in quick || permitsRoutine(link)) &&
            link in peers.values

    internal fun allowQuick(link: Link, allow: Boolean) {
        if (allow && !sky.reviews && sky.unlocked && link in peers.values) {
            quick.add(link)
            reviewOnly.remove(link)
        } else {
            quick.remove(link)
            reviewOnly.add(link)
        }
    }

    internal fun clearApprovals() {
        grantVersion++
        peers.values.forEach { sky.ui?.dismissPhone(it) }
        history.clear()
        files.clear()
        search.clear()
        quick.clear()
        outstanding.clear()
        reviewing = null
    }

    internal val history = PhoneHistory(sky, this)

    fun sendCommand(peer: String, text: String, together: Boolean = false) {
        if (!sky.unlocked || !Commands.remoteAllowed(text)) return
        val link = peers[peer] ?: return sky.show("Device disconnected.")
        val id = token()
        val payload = JSONObject().put("type", "action").put("id", id).put("value", text)
        outstanding[link] = id
        history.sent(link, id, text)
        sky.phoneStatus(
            "Sending to $peer…",
            PhoneUpdate(id, peer, PhoneSignal.SENDING, "Sending your request…"),
        )
        if (runCatching { link.send(payload.toString()) }.isFailure) {
            outstanding.remove(link)
            history.failed(link, id)
            return sky.phoneStatus(
                "Link busy. Try again.",
                PhoneUpdate(id, peer, PhoneSignal.STOPPED, "Link busy. Try again."),
            )
        }
        scope.launch {
            delay(35000)
            if (outstanding[link] == id) {
                outstanding.remove(link)
                history.failed(link, id)
                if (sky.unlocked && (together || sky.transfer?.id == id))
                    sky.phoneStatus(
                        "No reply from $peer. Check that it’s unlocked and up to date.",
                        PhoneUpdate(
                            id,
                            peer,
                            PhoneSignal.STOPPED,
                            "No reply. Check that the phone is unlocked.",
                        ),
                    )
            }
        }
    }

    private fun incoming(peer: String, id: String, text: String) {
        val link = peers[peer] ?: return
        if (id.isNotEmpty()) {
            if (id.length != 36 || UUID.fromString(id).toString() != id) return
            val recent = received.getOrPut(link) { ArrayDeque() }
            if (id in recent) return
            if (recent.size >= 64) recent.removeFirst()
            recent.addLast(id)
        }
        fun acknowledge(state: String) {
            if (id.isBlank() || peers[peer] !== link || !sky.unlocked) return
            val message = JSONObject().put("type", "receipt").put("id", id).put("value", state)
            runCatching { link.send(message.toString()) }
        }
        if (reviewing != null && Commands.clean(text) !in Commands.stop) return acknowledge("busy")
        val ticket = link to id
        sky.engine.remote(peer, text, id) { state ->
            if (state == "review") {
                reviewing = ticket
                scope.launch {
                    delay(30000)
                    if (reviewing === ticket) {
                        reviewing = null
                        sky.ui?.dismissPhone(link)
                        acknowledge("expired")
                    }
                }
            } else if (reviewing === ticket) reviewing = null
            acknowledge(state)
        }
    }

    private fun receipt(peer: String, id: String, state: String) {
        val link = peers[peer] ?: return
        if (outstanding[link] != id) return
        val signal =
            when (state) {
                "review" -> PhoneSignal.WAITING
                "started" -> PhoneSignal.STARTED
                else -> PhoneSignal.STOPPED
            }
        val (note, detail) =
            when (state) {
                "started" -> "$peer started the request." to "Blu started your request."
                "missing" -> "Chrome isn’t installed on $peer." to "Chrome isn’t installed."
                "access" ->
                    "Enable screen assistance on $peer." to "Enable screen assistance first."
                "review" -> "Waiting for $peer to approve." to "Waiting for approval…"
                "declined" -> "$peer declined the request." to "Request declined."
                "busy" -> "$peer is busy or in Guide mode." to "Busy or in Guide mode."
                "unavailable" ->
                    "Open Freefall on $peer to review this request." to
                        "Open Freefall to review this request."
                "blocked" ->
                    "Use $peer directly for that request." to
                        "Use that phone directly for this request."
                "stopped" -> "Stopped on $peer." to "Request stopped."
                "expired" -> "The request to $peer expired." to "Request expired."
                else -> return
            }
        if (state != "review") outstanding.remove(link)
        if (signal == PhoneSignal.STOPPED) history.failed(link, id)
        if (sky.transfer?.id == id) sky.phoneStatus(note, PhoneUpdate(id, peer, signal, detail))
    }

    fun sendText(peer: String, text: String) = send(peer, packet("text", text.take(3500)))

    private fun send(peer: String, msg: String) {
        val link = peers[peer] ?: return sky.show("Device disconnected.")
        runCatching {
                link.send(msg)
                sky.fileMotion(ActivityArt.SEND, hold = 2100)
                sky.show("Sent to $peer for review.")
            }
            .onFailure { sky.show("Link busy.") }
    }

    internal val files = PairedFiles(sky, this, scope)

    fun sendFile(peer: String, uri: Uri) {
        val link = peers[peer] ?: return sky.show("That phone disconnected.")
        files.send(uri, mapOf(peer to link))
    }

    internal fun sendNote(peer: String, body: String) {
        val link = peers[peer] ?: return
        scope.launch {
            runCatching { sendContents(peer, link, "Freefall.txt", body.encodeToByteArray()) }
                .onFailure { sky.show("The phone disconnected. Try sharing again.") }
        }
    }

    private suspend fun sendContents(peer: String, link: Link, name: String, content: ByteArray) {
        check(peers[peer] === link && sky.unlocked)
        link.send(packet("file", name.take(90)))
        for (i in content.indices step 16384) {
            check(peers[peer] === link)
            link.send(
                packet("chunk", encoded(content.copyOfRange(i, minOf(content.size, i + 16384))))
            )
            delay(12)
        }
        link.send(packet("end", content.size.toString()))
        sky.show("File sent to $peer for review.")
    }

    private fun review(link: Link, title: String, body: String, accept: () -> Unit): Unit? {
        val ui = sky.ui
        if (ui != null) return ui.confirmPhone(link, title, body, {}, accept)
        return sky.screen?.confirm(title, body, accept)
    }

    internal fun receive(peer: String, msg: String) {
        if (peers[peer] == null || !sky.unlocked || !scope.isActive || msg.length > 30000) return
        runCatching {
            val obj = JSONObject(msg)
            val data = obj.optString("value")
            if (obj.optString("type") != "stream")
                android.util.Log.d(
                    "FreefallMesh",
                    "event=receive peers=${peers.size} bytes=${msg.length}",
                )
            when (obj.optString("type")) {
                "askText" -> {
                    if (data.length != 36) return
                    val link = peers[peer] ?: return
                    val ui = sky.ui ?: return sky.show("Open Freefall to respond to $peer.")
                    val expires = android.os.SystemClock.elapsedRealtime() + 90000L
                    ui.chooseText(peer) { value ->
                        if (
                            peers[peer] === link &&
                                scope.isActive &&
                                sky.unlocked &&
                                value.length in 1..512 &&
                                shareable(value) &&
                                android.os.SystemClock.elapsedRealtime() < expires
                        )
                            send(
                                peer,
                                JSONObject()
                                    .put("type", "answerText")
                                    .put("id", data)
                                    .put("value", value)
                                    .toString(),
                            )
                    }
                }
                "answerText" -> {
                    val request = pendingText ?: return
                    if (
                        request.link !== peers[peer] ||
                            request.id != obj.optString("id") ||
                            data.length !in 1..512 ||
                            !shareable(data)
                    )
                        return
                    pendingText = null
                    request.received(data)
                }
                "photoReady" -> history.ready(peers[peer] ?: return, obj.optString("id"))
                "returnPhoto" -> history.sendBack(peers[peer] ?: return, obj.optString("id"))
                "files" -> search.receive(peers[peer] ?: return, obj)
                "resume" -> peers[peer]?.let { returns.learn(it, data) }
                "bye" -> peers[peer]?.let { remove(it.id) }
                "stream" -> files.receive(peer, peers[peer] ?: return, obj)
                "action" -> incoming(peer, obj.optString("id"), data)
                "receipt" -> receipt(peer, obj.optString("id"), data)
                "text" ->
                    if (shareable(data))
                        review(peers[peer] ?: return, "Copy from $peer?", data.take(500)) {
                            sky.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(peer, data.take(3500)))
                            sky.fileMotion(ActivityArt.RECEIVE, hold = 2300)
                            sky.show("Copied. Focus a field and say paste.")
                        } ?: sky.show("Open Freefall to receive text. Ask $peer to resend.")
                "file" ->
                    partial[peer] =
                        data.take(90).replace(Regex("[^a-zA-Z0-9 ._-]"), "_").trim('.') to
                            ByteArrayOutputStream()
                "chunk" ->
                    partial[peer]?.second?.let {
                        val block = bytes(data)
                        if (it.size() + block.size <= MAX_FILE) it.write(block)
                        else partial.remove(peer)
                    }
                "end" ->
                    partial.remove(peer)?.let { (name, stream) ->
                        require(stream.size() == data.toInt())
                        review(
                            peers[peer] ?: return,
                            "Save from $peer?",
                            "$name · ${stream.size()} bytes\nSave to Downloads?",
                        ) {
                            save(name, stream)
                        } ?: sky.show("Open Freefall and ask $peer to resend the file.")
                    }
                else -> Unit
            }
        }
    }

    private fun save(name: String, stream: ByteArrayOutputStream) {
        scope.launch {
            runCatching {
                    withContext(Dispatchers.IO) {
                        val resolver = sky.contentResolver
                        val values =
                            ContentValues().apply {
                                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                                put(
                                    MediaStore.MediaColumns.RELATIVE_PATH,
                                    Environment.DIRECTORY_DOWNLOADS + "/Freefall",
                                )
                                put(MediaStore.MediaColumns.IS_PENDING, 1)
                            }
                        val uri =
                            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
                        try {
                            resolver.openOutputStream(uri)!!.use { stream.writeTo(it) }
                            resolver.update(
                                uri,
                                ContentValues().apply {
                                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                                },
                                null,
                                null,
                            )
                        } catch (e: Exception) {
                            resolver.delete(uri, null, null)
                            throw e
                        }
                    }
                    sky.show("Saved to Downloads / Freefall")
                }
                .onFailure { sky.show("Couldn’t save this file.") }
        }
    }

    fun close() {
        clearApprovals()
        returns.close()
        received.clear()
        cancelPairing(notify = false)
        peers.values.toList().forEach { runCatching { it.stop() } }
        peers.clear()
        holdWifi(false)
        partial.clear()
        pending.clear()
        nearbyClient?.apply {
            stopDiscovery()
            stopAdvertising()
            stopAllEndpoints()
        }
    }
}
