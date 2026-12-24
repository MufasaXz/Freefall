package dev.mufasaxz.freefall

import android.os.Looper
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PairingFlowTest {
    @Test
    fun duplicateFactoryNamesAndInvalidCodes() {
        assertEquals("Phone 2", pairName("Main Phone", listOf("main phone")))
        assertEquals("Phone 3", pairName("Main Phone", listOf("Main Phone", "Phone 2")))
        assertEquals("Studio 2", pairName("Studio", listOf("studio")))
        assertEquals("Studio", pairName("Studio", listOf("Main Phone")))
        val cert = "A".repeat(160)
        val value =
            PairCode(
                    listOf("192.168.1.2"),
                    45211,
                    cert,
                    UUID.randomUUID().toString(),
                    listOf("Studio"),
                )
                .encode()
        assertEquals("Studio", PairCode.parse(value)!!.used.single())
        assertNull(PairCode.parse(value.replace("192.168.1.2", "8.8.8.8")))
        assertNull(PairCode.parse(value.replace("45211", "90")))
        assertNull(PairCode.parse("not a pairing code"))
        val controller = Robolectric.buildService(Session::class.java).create()
        val mesh = controller.get().mesh
        mesh.join("invalid")
        assertEquals(Mesh.Mode.IDLE, mesh.mode)
        assertTrue(mesh.pairingStatus.contains("code"))
        assertTrue(mesh.canJoin && mesh.canHost)
        controller.destroy()
    }

    @Test
    fun pairingPixelsRemainReadableAtDifferentDisplayDensities() {
        val cert = hostContext().second
        for (width in listOf(286, 320, 488, 576, 596, 720, 894, 1024)) {
            val invitation =
                PairCode(
                        listOf("192.168.43.1", "192.168.1.120"),
                        49151,
                        cert,
                        UUID.randomUUID().toString(),
                        listOf("Main Phone", "Phone 2"),
                    )
                    .encode()
            val pixels = PairCode.pixels(invitation, width)
            val photo = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, width, pixels)))
            assertEquals(invitation, QRCodeReader().decode(photo).text)
        }
    }

    @Test
    fun scanFullInviteAndExchangeNamesAndPayloadOverLocalTls() {
        val address =
            NetworkInterface.getNetworkInterfaces()
                .toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { Commands.validInviteHost(it.hostAddress.orEmpty()) }
        org.junit.Assume.assumeNotNull(address)
        val (tls, cert) = hostContext()
        val nonce = UUID.randomUUID().toString()
        val controller = Robolectric.buildService(Session::class.java).create()
        val service = controller.get()
        val mesh = service.mesh
        val result = CompletableFuture<List<String>>()
        val main = shadowOf(Looper.getMainLooper())
        fun await(test: () -> Boolean) {
            val limit = System.nanoTime() + 8000000000L
            while (!test() && System.nanoTime() < limit) {
                main.idle()
                Thread.sleep(10)
            }
            assertTrue(mesh.pairingStatus, test())
        }
        try {
            tls.serverSocketFactory.createServerSocket(0, 1, address).use { listener ->
                val code =
                    PairCode(
                            listOf(address!!.hostAddress!!),
                            listener.localPort,
                            cert,
                            nonce,
                            listOf("Main Phone"),
                        )
                        .encode()
                val pixels = PairCode.pixels(code, 576)
                val decoded =
                    QRCodeReader()
                        .decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(576, 576, pixels))))
                assertEquals(code, decoded.text)
                thread(isDaemon = true) {
                    try {
                        listener.accept().use { socket ->
                            socket.soTimeout = 5000
                            val input = DataInputStream(socket.getInputStream())
                            val output = DataOutputStream(socket.getOutputStream())
                            val key = input.readUTF()
                            val client = input.readUTF()
                            output.writeUTF("Main Phone")
                            output.flush()
                            result.complete(listOf(key, client, input.readUTF()))
                        }
                    } catch (e: Exception) {
                        result.completeExceptionally(e)
                    }
                }
                mesh.join(decoded.text)
                await { mesh.peers.isNotEmpty() || result.isDone }
                if (result.isCompletedExceptionally) result.get()
                assertEquals("Phone 2", service.sky.name)
                assertEquals("Main Phone", service.sky.savedName)
                assertEquals("Wi-Fi", mesh.peers["Main Phone"]?.transport)
                mesh.peers.getValue("Main Phone").send("test")
                await { result.isDone }
                assertEquals(listOf(nonce, "Phone 2", "test"), result.get())
                await { mesh.peers.isEmpty() }
                assertEquals("Main Phone", service.sky.name)
            }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun aDroppedPhoneReturnsWithoutANewCodeUntilItSaysGoodbye() {
        val controller = Robolectric.buildService(Session::class.java).create()
        val mesh = controller.get().mesh
        val main = shadowOf(Looper.getMainLooper())
        fun await(test: () -> Boolean) {
            val limit = System.nanoTime() + 8000000000L
            while (!test() && System.nanoTime() < limit) {
                main.idle()
                Thread.sleep(10)
            }
            assertTrue(mesh.pairingStatus, test())
        }
        class Phone(code: PairCode) {
            val socket =
                clientContext(code.certificate)
                    .socketFactory
                    .createSocket(code.addresses.first(), code.port) as javax.net.ssl.SSLSocket
            val input = DataInputStream(socket.getInputStream())
            val output = DataOutputStream(socket.getOutputStream())

            fun say(text: String) {
                output.writeUTF(text)
                output.flush()
            }

            fun hear(): CompletableFuture<String> =
                CompletableFuture.supplyAsync {
                    var line = input.readUTF()
                    while (line == "{}") line = input.readUTF()
                    line
                }
        }
        try {
            mesh.host()
            await { mesh.invite != null || mesh.mode == Mesh.Mode.IDLE }
            org.junit.Assume.assumeNotNull(mesh.invite)
            val first = Phone(requireNotNull(PairCode.parse(mesh.invite!!)))
            val greeting = CompletableFuture.supplyAsync {
                first.say(PairCode.parse(mesh.invite!!)!!.key)
                first.say("Phone 2")
                first.input.readUTF()
            }
            await { greeting.isDone }
            assertEquals("Main Phone", greeting.get())
            val offer = first.hear()
            await { offer.isDone }
            val packet = org.json.JSONObject(offer.get())
            assertEquals("resume", packet.getString("type"))
            val back = requireNotNull(PairCode.parse(packet.getString("value")))
            assertTrue(mesh.peers.containsKey("Phone 2"))
            mesh.allowQuick(mesh.peers.getValue("Phone 2"), false)

            first.socket.close()
            await { mesh.peers.isEmpty() }

            val wrong = Phone(back)
            wrong.say(UUID.randomUUID().toString())
            val refused = wrong.hear()
            await { refused.isDone }
            assertTrue(refused.isCompletedExceptionally)
            assertTrue(mesh.peers.isEmpty())

            val again = Phone(back)
            again.say(back.key)
            val answer = again.hear()
            await { answer.isDone }
            assertEquals("ok", answer.get())
            await { mesh.peers.containsKey("Phone 2") }
            // A phone that had to ask first still has to ask.
            assertFalse(mesh.permitsRoutine(mesh.peers.getValue("Phone 2")))

            again.say("""{"type":"bye","value":""}""")
            await { mesh.peers.isEmpty() }
            val gone = Phone(back)
            gone.say(back.key)
            val closed = gone.hear()
            await { closed.isDone }
            assertTrue(closed.isCompletedExceptionally)
        } finally {
            controller.destroy()
        }
    }
}
