package dev.mufasaxz.freefall

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.UUID
import org.json.JSONObject

/** Local, session-only suffixes let two fresh installs pair without overwriting a chosen name. */
internal fun pairName(value: String, occupied: Collection<String>): String {
    val base = Commands.device(value).ifEmpty { "Phone" }
    if (occupied.none { it.equals(base, true) }) return base
    val stem = if (base.equals("Main Phone", true)) "Phone" else base.take(20).trim()
    return generateSequence(2) { it + 1 }
        .map { "$stem $it" }
        .first { n -> occupied.none { it.equals(n, true) } }
}

/** Session numbering is display metadata only. It never grants access to any other link. */
internal data class PeerIntroduction(val name: String, val owner: Int = 0, val invited: Int = 0) {
    fun encode() = if (owner == 0) name else "$name#$owner:$invited"

    companion object {
        fun parse(value: String): PeerIntroduction {
            val name = Commands.device(value.substringBefore('#'))
            val slots = value.substringAfter('#', "")
            if (
                slots.length != 3 ||
                    slots[1] != ':' ||
                    slots[0] !in '1'..'3' ||
                    slots[2] !in '1'..'3' ||
                    slots[0] == slots[2]
            )
                return PeerIntroduction(name)
            return PeerIntroduction(name, slots[0].digitToInt(), slots[2].digitToInt())
        }
    }
}

/** Version 1 readers ignore the optional occupied-name list. Never log this value. */
internal class PairCode(
    val addresses: List<String>,
    val port: Int,
    val certificate: String,
    val key: String,
    val used: List<String>,
) {
    fun encode(): String =
        JSONObject()
            .apply {
                put("sky", 1)
                put("ip", addresses.joinToString(","))
                put("port", port)
                put("cert", certificate)
                put("key", key)
                put("used", used.joinToString(","))
            }
            .toString()

    companion object {
        /**
         * Dense QR codes occasionally produce false finder patterns. Round-trip the actual pixels
         * with the camera decoder before showing a code, trying another mask if needed.
         */
        fun pixels(raw: String, side: Int): IntArray {
            require(side in 160..1280)
            val writer = QRCodeWriter()
            for (correction in listOf(ErrorCorrectionLevel.M, ErrorCorrectionLevel.L)) {
                val hints =
                    mutableMapOf<EncodeHintType, Any>(EncodeHintType.ERROR_CORRECTION to correction)
                for (mask in -1..7) {
                    if (mask >= 0) hints[EncodeHintType.QR_MASK_PATTERN] = mask
                    val bits = writer.encode(raw, BarcodeFormat.QR_CODE, side, side, hints)
                    val pixels =
                        IntArray(side * side) { if (bits[it % side, it / side]) -16777216 else -1 }
                    val src = RGBLuminanceSource(side, side, pixels)
                    try {
                        if (QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src))).text == raw)
                            return pixels
                    } catch (_: ReaderException) {
                        // Use a different standards-compliant encoding of the same invitation.
                    }
                }
            }
            error("No readable pairing code")
        }

        fun parse(raw: String): PairCode? =
            runCatching {
                    require(raw.length in 1..4095)
                    val data = JSONObject(raw)
                    require(data.getInt("sky") == 1)
                    val hosts = data.getString("ip").split(",").distinct()
                    require(hosts.size in 1..5 && hosts.all(Commands::validInviteHost))
                    val port = data.getInt("port")
                    require(port in 1024..65535)
                    val key = data.getString("key")
                    require(UUID.fromString(key).toString() == key)
                    val cert = data.getString("cert")
                    require(cert.length in 80..3072)
                    val used = data.optString("used").split(",").take(3).map(Commands::device)
                    PairCode(hosts, port, cert, key, used)
                }
                .getOrNull()
    }
}
