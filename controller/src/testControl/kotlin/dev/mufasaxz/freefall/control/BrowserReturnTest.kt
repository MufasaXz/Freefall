package dev.mufasaxz.freefall.control

import android.content.Context
import java.net.Socket
import java.net.URI
import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowserReturnTest {
    @Test
    fun settingsRouterIsVisibleToHomeWithoutASecondLogin() {
        val provider = ModelProvider.AGENTROUTER
        try {
            val config =
                PlannerConfig(
                    provider.url,
                    "deepseek-v4.1-flash:free",
                    "fake-test",
                    provider = provider,
                )
            ModelSession.current = ModelSession(config, null)
            assertEquals("AgentRouter", BluControl.accountName)
            assertEquals("deepseek-v4.1-flash:free", BluControl.keyModelName)
        } finally {
            ModelSession.current = null
        }
        assertNull(BluControl.accountName)
    }

    @Test
    fun initialRegistrationAndNewCodeKeepTheIssuedClient() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("model_registration", Context.MODE_PRIVATE).edit().clear().commit()
        val first = ProviderLogin(ModelProvider.CHATGPT, app)
        val uri = first.authorize("http://127.0.0.1:12345/auth/callback")
        assertEquals("Freefall", uri.getQueryParameter("agent_name_hint"))
        assertNull(uri.getQueryParameter("prompt"))
        first.issuedClient(LoginCode("unused", "oaiapp_mock"))
        val retry = ProviderLogin(ModelProvider.CHATGPT, app)
        val next = retry.authorize("http://127.0.0.1:12346/auth/callback", true)
        assertEquals("oaiapp_mock", next.getQueryParameter("client_id"))
        assertNull(next.getQueryParameter("agent_name_hint"))
        assertEquals("consent", next.getQueryParameter("prompt"))
        assertEquals(
            uri.getQueryParameter("ext_agent_host_id"),
            next.getQueryParameter("ext_agent_host_id"),
        )
        for (key in listOf("state", "nonce", "code_challenge")) assertNotEquals(
            uri.getQueryParameter(key),
            next.getQueryParameter(key),
        )
        assertThrows(IllegalArgumentException::class.java) {
            retry.issuedClient(LoginCode("unused", "wrong"))
        }
    }

    @Test
    fun routerRegistrationAndCatalogue() {
        val app = RuntimeEnvironment.getApplication()
        val url =
            ProviderLogin(ModelProvider.OPENROUTER, app)
                .authorize("http://127.0.0.1:9876/auth/callback")
        assertEquals("never", url.getQueryParameter("expiration"))
        assertEquals("Freefall", url.getQueryParameter("key_label"))
        val bytes =
            """{"data":[{"id":"gpt-paid"},{"id":"other:free"},{"id":"deepseek-v4.1-flash","pricing":{"prompt":"0","completion":"0"}},{"id":"bad:free","pricing":{"request":"1"}},{"id":"ordinary","is_free":true},{"id":"qwen","pricing":{"prompt":0}},{"id":"other:free","free":false}]}"""
                .toByteArray()
        for (provider in listOf(ModelProvider.OPENROUTER, ModelProvider.AGENTROUTER)) {
            val models = parseModelIds(bytes, provider)
            assertEquals(listOf("deepseek-v4.1-flash", "ordinary"), models)
            assertEquals("deepseek-v4.1-flash", AgentRouterSetup.select(models))
        }
    }

    @Test
    fun callbackReportsDenialSeparatelyAndDoesNotEchoSecrets() {
        for (query in listOf("code=private_code", "error=access_denied")) BrowserSignIn().use {
            browser ->
            val task = FutureTask { browser.await("pending", "Received", "Cancelled") }
            Thread(task).start()
            val uri = URI(browser.callback)
            val response =
                Socket(uri.host, uri.port).use { socket ->
                    socket.soTimeout = 3500
                    socket
                        .getOutputStream()
                        .write(
                            "GET ${uri.path}?state=pending&$query HTTP/1.1\r\n\r\n".toByteArray()
                        )
                    socket.getInputStream().bufferedReader().readText()
                }
            assertFalse(response.contains("private_code"))
            assertTrue(response.endsWith(if (task.get() == null) "Cancelled" else "Received"))
            assertEquals(query.startsWith("code"), task.get() != null)
        }
    }
}
