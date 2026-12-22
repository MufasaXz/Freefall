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
            client.withBackup<Unit>(voice = true) {
                calls++
                throw CloudVoice.Failure("empty", 429, true)
            }
        }
        assertEquals(1, calls)
        assertFalse(CloudVoice.enabled)
        assertFalse(client.validRecording())
    }

    @Test
    fun duplicateKeysRateLimitsAndDisconnectsDoNotTriggerSwitch() {
        val client = start()
        assertThrows(CloudVoice.Failure::class.java) {
            CloudVoice(GEMINI).connect("example-primary-for-test", CloudVoice.HYDROGEN, true, true)
        }
        assertThrows(CloudVoice.Failure::class.java) {
            client.withBackup<Unit> { throw CloudVoice.Failure("rate", 429) }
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
