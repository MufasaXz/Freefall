package dev.mufasaxz.skydive

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.*
import java.net.InetAddress
import java.util.Base64
import javax.net.ssl.*
import kotlin.concurrent.thread
import okhttp3.tls.*
import org.junit.Assert.*
import org.junit.Test

class PairingTest {
    private fun certificate() =
        HeldCertificate.Builder().ecdsa256().commonName("Local phone").build()

    private fun roundTrip(pinMatches: Boolean) {
        val host = certificate()
        val pin = if (pinMatches) host else certificate()
        val key = Base64.getEncoder().encodeToString(pin.certificate.encoded)
        val matrix = QRCodeWriter().encode(key, BarcodeFormat.QR_CODE, 720, 720)
        val px = IntArray(720 * 720) { if (matrix[it % 720, it / 720]) -16777216 else -1 }
        val result =
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(720, 720, px))))
        assertEquals(key, result.text)
        val tls = HandshakeCertificates.Builder().heldCertificate(host).build().sslContext()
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
