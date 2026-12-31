package dev.mufasaxz.freefall.control

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.InvalidKeyException
import java.security.KeyStore
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Keeps connected providers through restarts and app updates. The file holds only ciphertext, and
 * its AES key never leaves the Android Keystore. Disconnecting a provider removes it from here.
 *
 * Permission to read the screen is not stored here. Each connection starts without it.
 */
object SavedConnections {
    private const val ALIAS = "freefall.providers"
    private const val BLOB = "providers"
    private const val IV_BYTES = 12
    private const val CIPHER = "AES/GCM/NoPadding"

    internal var secret: () -> SecretKey = ::keystoreKey
    private val waiting = AtomicBoolean()
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "providers").apply { isDaemon = true } }

    /** Call once when the app starts, before anything asks which provider is connected. */
    fun start(context: Context) {
        val app = context.applicationContext
        ModelSession.changed = null
        ModelSession.restore(read(app))
        ModelSession.changed = {
            if (!waiting.getAndSet(true)) writer.execute {
                waiting.set(false)
                write(app)
            }
        }
    }

    private fun store(context: Context) = context.getSharedPreferences("connections", Context.MODE_PRIVATE)

    @Synchronized internal fun write(context: Context) {
        // Reading an account can wait for a sign-in refresh, so the session lock isn't held for it.
        val rows = ModelSession.kept().mapNotNull(::pack)
        if (rows.isEmpty()) return store(context).edit(commit = true) { remove(BLOB) }
        val plain = JSONArray(rows).toString().encodeToByteArray()
        val sealed = runCatching { seal(plain) }.recoverCatching { seal(plain) }.getOrNull()
        // An old copy could still hold a key that was just disconnected.
        store(context).edit(commit = true) { if (sealed == null) remove(BLOB) else putString(BLOB, sealed) }
    }

    @Synchronized internal fun read(context: Context): List<ModelSession> {
        val blob = store(context).getString(BLOB, null) ?: return emptyList()
        return try {
            val rows = JSONArray(open(blob).decodeToString())
            (0 until rows.length()).mapNotNull { i -> runCatching { unpack(rows.getJSONObject(i)) }.getOrNull() }
        } catch (e: Exception) {
            // Only a copy that can never be read again is dropped. A busy Keystore may work next time.
            if (e is AEADBadTagException || e is InvalidKeyException || e is JSONException || e is IllegalArgumentException)
                store(context).edit(commit = true) { remove(BLOB) }
            emptyList()
        }
    }

    private fun seal(plain: ByteArray): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
    }

    private fun open(blob: String): ByteArray {
        val bytes = Base64.decode(blob, Base64.NO_WRAP)
        require(bytes.size > IV_BYTES)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
    }

    private fun pack(session: ModelSession): JSONObject? {
        val config = session.config
        if (!config.isValid || config.provider == ModelProvider.MUSE) return null
        val account = config.account?.let { it.saved() ?: return null }
        return JSONObject()
            .put("provider", config.provider.name).put("url", config.baseUrl).put("model", config.model)
            .put("token", config.token).put("noThinking", config.noThinking)
            .putOpt("effort", config.effort).putOpt("account", account)
            .putOpt("input", session.rates?.input?.toPlainString()).putOpt("output", session.rates?.output?.toPlainString())
            .put("home", session.homeRequests).put("voice", session.voiceConsent).put("listen", session.listenConsent)
            .putOpt("fallback", session.fallbackModel).putOpt("speech", session.speechModel)
            .putOpt("light", session.lightModel)
            .putOpt("art", session.artModel).put("images", JSONArray(session.imageModels))
            .putOpt("backup", session.backup?.let(::pack))
    }

    private fun unpack(row: JSONObject): ModelSession? {
        fun text(name: String) = row.opt(name) as? String
        val provider = ModelProvider.valueOf(row.getString("provider"))
        val config = PlannerConfig(row.getString("url"), row.getString("model"), row.getString("token"),
            row.getBoolean("noThinking"), provider,
            row.optJSONObject("account")?.let { ProviderAccount.restore(provider, it) }, text("effort"))
        if (!config.isValid) return null
        val input = text("input")
        val output = text("output")
        val rates = if (input == null || output == null) null else TokenRates(input.toBigDecimal(), output.toBigDecimal())
        return ModelSession(config, rates).apply {
            homeRequests = row.getBoolean("home")
            voiceConsent = row.getBoolean("voice")
            // Missing in connections from before the phone understood speech itself.
            listenConsent = row.optBoolean("listen")
            fallbackModel = text("fallback")
            // Connections saved by an earlier build named a slower model here.
            speechModel = if (provider == ModelProvider.GEMINI) CloudVoice.QUICK else text("speech")
            lightModel = text("light")
            artModel = text("art")
            imageModels = row.getJSONArray("images").let { a -> (0 until a.length()).map(a::getString) }
            backup = row.optJSONObject("backup")?.let { runCatching { unpack(it) }.getOrNull() }
        }
    }

    private fun keystoreKey(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }
}
