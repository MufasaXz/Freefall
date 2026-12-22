package dev.mufasaxz.skydive

import android.content.*
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.io.*
import java.net.*
import java.security.*
import java.security.cert.CertificateFactory
import java.util.*
import javax.net.ssl.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject

private const val SERVICE = "dev.mufasaxz.skydive.v1"
private const val MAX_FILE = 8 * 1024 * 1024

private fun bytes(s: String) = Base64.getDecoder().decode(s)

private fun encoded(b: ByteArray) = Base64.getEncoder().encodeToString(b)

private fun packet(type: String, value: String) =
    JSONObject().put("type", type).put("value", value).toString()

private fun token() = UUID.randomUUID().toString()

// The QR carries a pinned public certificate and a short-lived, single-use invitation.
// No client accepts an untrusted certificate, even on a private hotspot.
private fun hostContext(): Pair<SSLContext, String> {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val alias = "skydive.local"
    if (!store.containsAlias(alias)) {
        val spec =
            KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
                )
                .setKeySize(256)
                .setDigests(
                    KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384,
                    KeyProperties.DIGEST_SHA512,
                )
                .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(spec)
            generateKeyPair()
        }
    }
    val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    km.init(store, null)
    val tls = SSLContext.getInstance("TLS").apply { init(km.keyManagers, null, null) }
    return tls to encoded(store.getCertificate(alias).encoded)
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
    )

    val peers = linkedMapOf<String, Link>()
    private val scope = session.scope
    private var server: SSLServerSocket? = null
    private var nonce = ""
    private var certificate = ""
    private var addresses = listOf<String>()
    private var hosting = false
    private var nearbyClient: ConnectionsClient? = null
    private val pending = mutableMapOf<String, String>()
    private val partial = mutableMapOf<String, Pair<String, ByteArrayOutputStream>>()
    private var attempt = 0
    var invite: String? = null
        private set

    private fun refresh() {
        if (sky.session === session) {
            session.notification()
            sky.ui?.devicesChanged()
        }
    }

    private fun rotate() {
        nonce = token()
        invite =
            if (hosting && peers.size < 2 && server != null)
                JSONObject()
                    .apply {
                        put("sky", 1)
                        put("ip", addresses.joinToString(","))
                        put("port", server!!.localPort)
                        put("cert", certificate)
                        put("key", nonce)
                    }
                    .toString()
            else null
        val current = nonce
        if (invite != null)
            scope.launch {
                delay(120000)
                if (nonce == current) {
                    nonce = ""
                    invite = null
                    refresh()
                }
            }
        refresh()
    }

    fun host(nearby: Boolean) {
        if (server != null) {
            rotate()
            if (nearby) advertise()
            return
        }
        hosting = true
        if (nearby) advertise()
        scope.launch {
            runCatching {
                    val (ssl, cert) = withContext(Dispatchers.IO) { hostContext() }
                    certificate = cert
                    addresses =
                        NetworkInterface.getNetworkInterfaces()
                            .toList()
                            .filter {
                                it.isUp &&
                                    !it.isLoopback &&
                                    !it.name.startsWith("rmnet") &&
                                    !it.name.startsWith("tun")
                            }
                            .flatMap { it.inetAddresses.toList() }
                            .mapNotNull { it.hostAddress }
                            .filter(Commands::validInviteHost)
                            .distinct()
                            .take(5)
                    if (addresses.isEmpty()) {
                        sky.show("No local Wi-Fi address. Use Nearby or start a hotspot.")
                        return@launch
                    }
                    val listener =
                        withContext(Dispatchers.IO) {
                            ssl.serverSocketFactory.createServerSocket(0, 3) as SSLServerSocket
                        }
                    server = listener
                    rotate()
                    sky.show("Scan the code from another phone. It expires in two minutes.")
                    withContext(Dispatchers.IO) {
                        while (isActive && !listener.isClosed) {
                            val socket = listener.accept() as SSLSocket
                            if (!Commands.validInviteHost(socket.inetAddress.hostAddress.orEmpty()))
                                socket.close()
                            else
                                scope.launch(Dispatchers.IO) {
                                    runCatching { connect(socket, null) }
                                }
                        }
                    }
                }
                .onFailure { if (isActive) sky.show("Wi-Fi host unavailable. Try Nearby.") }
        }
    }

    fun join(raw: String, nearby: Boolean) {
        if (hosting || peers.isNotEmpty())
            return sky.show("End this session before joining another host.")
        val data =
            runCatching {
                    require(raw.length < 4096)
                    JSONObject(raw).also {
                        require(it.getInt("sky") == 1 && it.getInt("port") in 1024..65535)
                        val hosts = it.getString("ip").split(",")
                        require(hosts.size <= 5 && hosts.all(Commands::validInviteHost))
                        require(it.getString("key").length == 36)
                    }
                }
                .getOrNull() ?: return sky.show("Scan a valid Freefall code.")
        val generation = ++attempt
        sky.show("Connecting over local Wi-Fi…")
        scope.launch(Dispatchers.IO) {
            for (ip in data.getString("ip").split(",")) {
                if (!isActive || generation != attempt) return@launch
                val connected = runCatching {
                    val ssl = clientContext(data.getString("cert"))
                    val socket = ssl.socketFactory.createSocket() as SSLSocket
                    socket.use {
                        it.connect(InetSocketAddress(ip, data.getInt("port")), 2300)
                        connect(it, data.getString("key"))
                    }
                }
                if (connected.isSuccess) return@launch
            }
            withContext(Dispatchers.Main) {
                if (generation == attempt && peers.isEmpty()) {
                    if (nearby) discover()
                    else sky.show("Couldn’t connect. Check Wi-Fi or enable Nearby.")
                }
            }
        }
    }

    private suspend fun connect(client: SSLSocket, key: String?) =
        client.use { socket ->
            socket.soTimeout = 8000
            socket.startHandshake()
            val input = DataInputStream(socket.getInputStream().buffered())
            val output = DataOutputStream(socket.getOutputStream().buffered())
            if (key != null) {
                output.writeUTF(key)
                output.writeUTF(sky.name)
                output.flush()
            }
            val challenge = if (key == null) input.readUTF() else null
            val peer = Commands.device(input.readUTF())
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
                require(sky.unlocked && sky.session === session)
                if (challenge != null) require(nonce.isNotBlank() && nonce == challenge)
                require(add(peer, link))
                if (challenge != null) rotate()
            }
            try {
                if (key == null) {
                    output.writeUTF(sky.name)
                    output.flush()
                }
                socket.soTimeout = 16000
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
                            if (peers[peer] === link) receive(peer, text)
                        }
                    }
                } finally {
                    writer.cancel()
                    heartbeat.cancel()
                }
            } catch (_: IOException) {
                /* Closing either end ends the session link. */
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { remove(id) }
            }
        }

    private fun add(name: String, link: Link): Boolean {
        if (
            name.isBlank() ||
                (peers.keys + sky.name).any { it.equals(name, true) } ||
                peers.size >= if (hosting) 2 else 1
        ) {
            sky.show("Choose distinct names and connect at most three phones.")
            return false
        }
        if (!sky.unlocked) return false
        peers[name] = link
        val history = sky.prefs.getStringSet("known", emptySet()).orEmpty()
        sky.prefs.edit().putStringSet("known", (peers.keys + history).take(2).toSet()).apply()
        if (!hosting) nearbyClient?.stopDiscovery()
        sky.show("Connected to $name")
        refresh()
        return true
    }

    private fun remove(id: String) {
        val name = peers.entries.firstOrNull { it.value.id == id }?.key ?: return
        partial.remove(name)
        peers.remove(name)?.let { runCatching { it.stop() } }
        sky.show("$name disconnected")
        refresh()
    }

    fun disconnect(name: String) {
        peers[name]?.let { remove(it.id) }
    }

    private fun nearby() =
        nearbyClient ?: Nearby.getConnectionsClient(sky).also { nearbyClient = it }

    private fun advertise() {
        runCatching {
            nearby().stopAdvertising()
            nearby()
                .startAdvertising(
                    sky.name,
                    SERVICE,
                    lifecycle,
                    AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
                )
                .addOnFailureListener {
                    sky.show("Nearby unavailable. You can still pair on Wi-Fi.")
                }
        }
    }

    fun discover() {
        if (hosting || peers.isNotEmpty())
            return sky.show("End the current session before joining.")
        sky.show("Looking nearby… Keep both phones unlocked.")
        runCatching {
                nearby().stopDiscovery()
                nearby()
                    .startDiscovery(
                        SERVICE,
                        object : EndpointDiscoveryCallback() {
                            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
                                if (pending.isEmpty() && scope.isActive && peers.isEmpty())
                                    nearby().requestConnection(sky.name, id, lifecycle)
                            }

                            override fun onEndpointLost(id: String) {
                                pending.remove(id)
                            }
                        },
                        DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build(),
                    )
                    .addOnFailureListener {
                        sky.show("Enable Bluetooth, Wi-Fi and Nearby permissions on both phones.")
                    }
            }
            .onFailure { sky.show("Nearby needs Google Play services.") }
    }

    private val lifecycle =
        object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
                val ui = sky.ui
                val name = Commands.device(info.endpointName)
                val digits = info.authenticationDigits
                if (
                    !scope.isActive ||
                        !sky.unlocked ||
                        ui == null ||
                        digits.isNullOrBlank() ||
                        pending.isNotEmpty() ||
                        info.isIncomingConnection != hosting
                ) {
                    nearby().rejectConnection(id)
                    return
                }
                pending[id] = name
                ui.confirm(
                    "Pair with $name?",
                    "Only accept if both screens show $digits.",
                    reject = {
                        pending.remove(id)
                        nearby().rejectConnection(id)
                    },
                ) {
                    if (scope.isActive && pending.containsKey(id))
                        nearby().acceptConnection(id, payload)
                }
            }

            override fun onConnectionResult(id: String, result: ConnectionResolution) {
                val name = pending.remove(id) ?: return
                if (!result.status.isSuccess || !scope.isActive) {
                    sky.show("Nearby pairing ended.")
                    return
                }
                if (
                    !add(
                        name,
                        Link(
                            id,
                            "Nearby",
                            { msg ->
                                nearby()
                                    .sendPayload(id, Payload.fromBytes(msg.toByteArray()))
                                    .addOnFailureListener { sky.show("Transfer interrupted") }
                            },
                            { nearby().disconnectFromEndpoint(id) },
                        ),
                    )
                )
                    nearby().disconnectFromEndpoint(id)
            }

            override fun onDisconnected(id: String) {
                remove(id)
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

    fun sendCommand(peer: String, text: String) {
        if (Commands.remoteAllowed(text)) send(peer, packet("action", text))
    }

    fun sendText(peer: String, text: String) = send(peer, packet("text", text.take(3500)))

    private fun send(peer: String, msg: String) {
        val link = peers[peer] ?: return sky.show("Device disconnected.")
        runCatching {
                link.send(msg)
                sky.show("Sent to $peer for review.")
            }
            .onFailure { sky.show("Link busy.") }
    }

    fun sendFile(peer: String, uri: Uri) {
        val link = peers[peer] ?: return
        scope.launch {
            runCatching {
                    val (name, content) =
                        withContext(Dispatchers.IO) {
                            val resolver = sky.contentResolver
                            val name =
                                resolver
                                    .query(
                                        uri,
                                        arrayOf(OpenableColumns.DISPLAY_NAME),
                                        null,
                                        null,
                                        null,
                                    )
                                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                                    ?: "Shared file"
                            val data = ByteArrayOutputStream()
                            resolver.openInputStream(uri)!!.use {
                                val buf = ByteArray(16384)
                                while (true) {
                                    val n = it.read(buf)
                                    if (n < 0) break
                                    require(data.size() + n <= MAX_FILE)
                                    data.write(buf, 0, n)
                                }
                            }
                            name to data.toByteArray()
                        }
                    link.send(packet("file", name.take(90)))
                    for (i in content.indices step 16384) {
                        check(peers[peer] === link)
                        link.send(
                            packet(
                                "chunk",
                                encoded(content.copyOfRange(i, minOf(content.size, i + 16384))),
                            )
                        )
                        delay(12)
                    }
                    link.send(packet("end", content.size.toString()))
                    sky.show("File sent to $peer for review.")
                }
                .onFailure { sky.show("Use Quick Share for files over 8 MB, or reconnect.") }
        }
    }

    private fun review(title: String, body: String, accept: () -> Unit): Unit? {
        val ui = sky.ui
        if (ui != null) return ui.confirm(title, body, accept = accept)
        return sky.screen?.confirm(title, body, accept)
    }

    private fun receive(peer: String, msg: String) {
        if (!sky.unlocked || !scope.isActive || msg.length > 30000) return
        runCatching {
            val obj = JSONObject(msg)
            val data = obj.optString("value")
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
                "action" -> sky.engine.remote(peer, data.take(1500))
                "text" ->
                    if (shareable(data))
                        review("Copy from $peer?", data.take(500)) {
                            sky.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(peer, data.take(3500)))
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
        nonce = ""
        invite = null
        attempt++
        runCatching { server?.close() }
        peers.values.toList().forEach { runCatching { it.stop() } }
        peers.clear()
        partial.clear()
        pending.clear()
        nearbyClient?.apply {
            stopDiscovery()
            stopAdvertising()
            stopAllEndpoints()
        }
    }
}
