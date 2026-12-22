package dev.mufasaxz.freefall

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.*
import java.net.InetAddress
import javax.net.ssl.*
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

class PairingTest {
    private fun roundTrip(pinMatches: Boolean) {
        val (tls, pin) = hostContext()
        val key = if (pinMatches) pin else hostContext().second.also { assertNotEquals(pin, it) }
        val px = PairCode.pixels(key, 720)
        val result =
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(720, 720, px))))
        assertEquals(key, result.text)
        val address = InetAddress.getLoopbackAddress()
        tls.serverSocketFactory.createServerSocket(0, 1, address).use { listener ->
            val server =
                thread(isDaemon = true) {
                    runCatching { listener.accept().use { it.getOutputStream().write(42) } }
                }
            try {
                clientContext(result.text)
                    .socketFactory
                    .createSocket(address, listener.localPort)
                    .use {
                        it.soTimeout = 4000
                        (it as SSLSocket).startHandshake()
                        assertTrue(pinMatches)
                        assertEquals(42, it.getInputStream().read())
                    }
            } catch (e: SSLHandshakeException) {
                if (pinMatches) throw e
            } finally {
                server.join(4000)
            }
        }
    }

    @Test fun phoneFromCode() = roundTrip(true)

    @Test fun differentPhoneRejected() = roundTrip(false)
}
