package dev.mufasaxz.freefall.control

import android.content.Context
import javax.crypto.KeyGenerator
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SavedConnectionsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("connections", Context.MODE_PRIVATE)
    private val original = SavedConnections.secret
    private fun key() = KeyGenerator.getInstance("AES").run { init(256); generateKey() }

    @Before
    fun prepare() {
        ModelSession.current = null
        val key = key()
        SavedConnections.secret = { key }
    }

    @After
    fun clear() {
        ModelSession.changed = null
        ModelSession.current = null
        SavedConnections.secret = original
    }

    /** The process ends without anyone disconnecting, as it does for an update. */
    private fun restart() {
        ModelSession.changed = null
        ModelSession.current = null
        SavedConnections.start(context)
    }

    private fun eventually(check: () -> Boolean) {
        val until = System.nanoTime() + 5_000_000_000
        while (!check() && System.nanoTime() < until) Thread.sleep(10)
        assertTrue(check())
    }

    @Test
    fun everyProviderIsStillConnectedAfterAnUpdate() {
        ModelSession.connect(ModelSession(PlannerConfig(ModelProvider.AGENTROUTER.url, "example-chat", "sk-router-for-tests",
            provider = ModelProvider.AGENTROUTER), null).apply { homeRequests = true; artModel = "example-artist" })
        CloudVoice(CloudVoice.Provider.GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        CloudVoice(CloudVoice.Provider.OPENAI).connect("sk-test-backup-for-tests", "gpt-5.4-mini", false, true)
        CloudVoice.sharing(1)
        SavedConnections.write(context)
        restart()
        assertEquals("Gemini", BluControl.accountName)
        assertEquals(listOf("AgentRouter"), BluControl.standbyNames)
        assertEquals("example-primary-for-test", ModelSession.current!!.config.token)
        assertFalse("Only the phone turns speech into words", CloudVoice.listens)
        assertEquals(CloudVoice.Provider.OPENAI, CloudVoice.backupProvider)
        assertEquals("example-artist", ModelSession.standby.single().artModel)
        assertEquals("Screen access is never restored from the saved key", 0, CloudVoice.sharing)
    }

    @Test
    fun aProviderFromAnOlderBuildSpeaksButNoLongerListens() {
        CloudVoice(CloudVoice.Provider.GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        val methods = SavedConnections::class.java.declaredMethods.onEach { it.isAccessible = true }
        val row = methods.first { it.name == "pack" }.invoke(SavedConnections, ModelSession.current) as JSONObject
        assertTrue(row.getBoolean("voice"))
        assertFalse(row.has("listen"))
        row.put("listen", true)
        val old = methods.first { it.name == "unpack" }.invoke(SavedConnections, row) as ModelSession
        assertTrue(old.voiceConsent)
        assertFalse(old.listenConsent)
    }

    @Test
    fun signInKeepsItsLatestTokens() {
        fun reply(access: String, refresh: String) = JSONObject().put("scope", "chatgpt.tokens.use.direct")
            .put("token_type", "Bearer").put("access_token", access).put("refresh_token", refresh).put("expires_in", 1)
        SavedConnections.start(context)
        val account = ProviderAccount.chatGpt("client", reply("first", "refresh-one"))
        ModelSession.connect(ModelSession(PlannerConfig(ModelProvider.CHATGPT.url, "example-chat",
            provider = ModelProvider.CHATGPT, account = account), null))
        eventually { prefs.contains("providers") }
        assertEquals("second", account.bearer { _, _ -> reply("second", "refresh-two").toString() })
        eventually { SavedConnections.read(context).single().config.account!!.saved()!!.getString("access") == "second" }
        restart()
        var sent = ""
        ModelSession.current!!.config.account!!.bearer { _, body -> sent = body; reply("third", "refresh-three").toString() }
        assertTrue(sent, "refresh-two" in sent)
    }

    @Test
    fun disconnectingRemovesTheSavedKeyAndNothingIsStoredInTheClear() {
        SavedConnections.start(context)
        CloudVoice(CloudVoice.Provider.GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        eventually { prefs.contains("providers") }
        assertFalse(prefs.all.toString().contains("example-primary"))
        CloudVoice.disconnect()
        eventually { !prefs.contains("providers") }
        restart()
        assertNull(ModelSession.current)
    }

    @Test
    fun aCopyIsDroppedOnlyWhenItCanNeverBeRead() {
        CloudVoice(CloudVoice.Provider.GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        SavedConnections.write(context)
        val working = SavedConnections.secret
        SavedConnections.secret = { throw java.security.ProviderException("busy") }
        restart()
        assertNull(ModelSession.current)
        SavedConnections.secret = working
        restart()
        assertNotNull(ModelSession.current)
        val other = key()
        SavedConnections.secret = { other }
        restart()
        assertNull(ModelSession.current)
        assertFalse(prefs.contains("providers"))
    }
}
