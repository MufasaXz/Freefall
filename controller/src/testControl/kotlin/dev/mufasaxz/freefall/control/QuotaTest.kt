package dev.mufasaxz.freefall.control

import dev.mufasaxz.freefall.control.CloudVoice.Provider.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuotaTest {
    private val notifications = mutableListOf<String>()

    private fun start(voice: Boolean = true): CloudVoice {
        CloudVoice.quotaNotice = { notifications.add(it) }
        CloudVoice(GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        CloudVoice.sharing(2)
        CloudVoice(OPENAI).connect("sk-test-backup-for-tests", "gpt-5.4-mini", voice, true)
        return CloudVoice()
    }

    @After
    fun clear() {
        ModelRest.clear()
        CloudVoice.quotaNotice = null
        ModelSession.current = null
    }

    @Test
    fun dailyOrBillingExhaustionIsDifferentFromRateLimiting() {
        fun empty(body: String, status: Int = 429) = Quota.exhausted(status, JSONObject(body))
        assertTrue(empty("""{"code":"insufficient_quota"}"""))
        assertFalse(empty("""{"code":"insufficient_quota"}""", 403))
        assertFalse(empty("""{"code":"rate_limit_exceeded"}"""))
        assertFalse(empty("""{"status":"RESOURCE_EXHAUSTED","message":"Please retry in 1s"}"""))
        assertFalse(
            empty(
                """{"status":"RESOURCE_EXHAUSTED","message":"You exceeded your current quota","details":[{"violations":[{"quotaId":"TokensPerMinutePerModel"}]}]}"""
            )
        )
        assertTrue(
            empty(
                """{"status":"RESOURCE_EXHAUSTED","details":[{"violations":[{"quotaId":"RequestsPerDayPerModel"}]}]}"""
            )
        )
        assertTrue(empty("""{"message":"Insufficient credits"}""", 402))
        assertFalse(empty("""{"metadata":{"reason":"in_flight_budget_exhausted"}}""", 402))
    }

    @Test
    fun rejectedRequestUsesItsOwnBackupKeyOnceAndResetsScreenAccess() {
        val client = start()
        val stale = CloudVoice()
        val hosts = mutableListOf<String>()
        val result =
            client.withBackup {
                val config = ModelSession.current!!.config
                val req = replyRequest(config.token, config.model, "hello", null)
                hosts.add(req.url.host)
                if (hosts.size == 1) throw CloudVoice.Failure("empty", 429, true)
                assertNull(req.header("x-goog-api-key"))
                assertEquals("Bearer sk-test-backup-for-tests", req.header("Authorization"))
                "ok"
            }
        assertEquals("ok", result)
        assertEquals(listOf("generativelanguage.googleapis.com", "api.openai.com"), hosts)
        assertEquals(0, CloudVoice.sharing)
        assertTrue(client.stillConnected())
        assertFalse(stale.stillConnected())
        assertNull(CloudVoice.backupProvider)
        assertEquals(1, notifications.size)
        assertTrue(notifications.single().contains("OpenAI"))
        CloudVoice.disconnect()
        assertFalse(client.stillConnected())
    }

    private fun router() =
        ModelSession(
            PlannerConfig(
                ModelProvider.AGENTROUTER.url, "example-flash", "sk-example-router-key",
                provider = ModelProvider.AGENTROUTER,
            ),
            null,
        ).apply { homeRequests = true }

    @Test
    fun aSecondProviderKeepsTheFirstConnectedAndEitherCanTakeOver() {
        CloudVoice.quotaNotice = { notifications.add(it) }
        CloudVoice(GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        val gemini = ModelSession.current!!
        val other = router()
        ModelSession.connect(other)
        assertEquals("AgentRouter", BluControl.accountName)
        assertEquals(listOf("Gemini"), BluControl.standbyNames)
        // Photos, speech and search still have the provider that can do them.
        assertEquals(GEMINI, CloudVoice.provider)

        assertSame(gemini, Quota.promote(other, 60_000, "reached its limit"))
        assertSame(gemini, other.following())
        assertTrue(other.inUse)
        assertEquals(listOf("AgentRouter"), BluControl.standbyNames)
        assertEquals("AgentRouter reached its limit. I switched to Gemini.", notifications.single())
        // The first one is still resting, so a second failure has nowhere to go and doesn't loop.
        assertNull(Quota.promote(gemini, 60_000, "took too long"))
        assertSame(gemini, ModelSession.current)
        other.restUntil = 0
        assertSame(other, Quota.promote(gemini, 60_000, "took too long"))
        assertSame(other, other.following())

        BluControl.forgetProvider()
        assertSame(gemini, ModelSession.current)
        assertFalse(other.inUse)
        BluControl.forgetProvider()
        assertNull(ModelSession.current)
    }

    @Test
    fun aBusyOrRejectedProviderHandsChatToTheOther() {
        for (status in listOf(401, 408, 429, 503)) {
            ModelSession.current = null
            val client = start()
            var calls = 0
            assertEquals("ok", client.withBackup { if (calls++ == 0) throw CloudVoice.Failure("no", status) else "ok" })
            assertEquals(OPENAI, CloudVoice.provider)
        }
    }

    @Test
    fun screenContentsOnlyMoveToAProviderThatWasAllowed() {
        val first = router()
        CloudVoice(GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true)
        val second = ModelSession.current!!
        ModelSession.connect(first)
        first.access = ScreenAccess.CONTROLS
        assertNull(Quota.promote(first) { it.access != ScreenAccess.GOAL })
        assertSame(first, ModelSession.current)
        second.access = ScreenAccess.CONTROLS
        assertSame(second, Quota.promote(first) { it.access != ScreenAccess.GOAL })
    }

    @Test
    fun drawingsUseTheMostCapableListedModel() {
        val models = listOf("deepseek-v4-flash", "glm-5", "gpt-5-mini", "tts-large")
        assertEquals("deepseek-v4-flash", AgentRouterSetup.select(models))
        assertEquals("glm-5", AgentRouterSetup.artist(models))
        assertNull(AgentRouterSetup.artist(listOf("deepseek-v4-flash", "gpt-5-mini")))
    }

    @Test
    fun noBackupDoesNotNagOrLoop() {
        val client = start()
        CloudVoice.removeBackup()
        repeat(3) {
            assertThrows(CloudVoice.Failure::class.java) {
                client.withBackup<Unit> { throw CloudVoice.Failure("empty", 429, true) }
            }
        }
        assertEquals(1, notifications.size)
        assertEquals(GEMINI, CloudVoice.provider)
    }

    @Test
    fun noVoiceReplayWithoutSecondConsent() {
        val client = start(false)
        var calls = 0
        assertThrows(CloudVoice.Failure::class.java) {
            client.withBackup<Unit>(CloudVoice::validRecording) {
                calls++
                throw CloudVoice.Failure("empty", 429, true)
            }
        }
        assertEquals(1, calls)
        assertFalse(CloudVoice.listens)
        assertFalse(client.validRecording())
    }

    @Test
    fun duplicateKeysRefusalsAndDisconnectsDoNotTriggerSwitch() {
        val client = start()
        assertThrows(CloudVoice.Failure::class.java) {
            CloudVoice(GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true, true)
        }
        assertThrows(CloudVoice.Failure::class.java) {
            client.withBackup<Unit> { throw CloudVoice.Failure("refused", 400) }
        }
        assertEquals(GEMINI, CloudVoice.provider)
        assertThrows(CloudVoice.Failure::class.java) {
            client.withBackup<Unit> {
                CloudVoice.disconnect()
                throw CloudVoice.Failure("late", 429, true)
            }
        }
        assertNull(CloudVoice.provider)
        assertTrue(notifications.isEmpty())
    }
}
