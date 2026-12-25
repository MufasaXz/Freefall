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
    fun routerCatalogue() {
        val bytes =
            """{"data":[{"id":"gpt-paid"},{"id":"other:free"},{"id":"deepseek-v4.1-flash","pricing":{"prompt":"0","completion":"0"}},{"id":"bad:free","pricing":{"request":"1"}},{"id":"ordinary","is_free":true},{"id":"qwen","pricing":{"prompt":0}},{"id":"other:free","free":false}]}"""
                .toByteArray()
        for (provider in listOf(ModelProvider.AGENTROUTER)) {
            val models = parseModelIds(bytes, provider)
            assertEquals(listOf("deepseek-v4.1-flash", "ordinary"), models)
            assertEquals("deepseek-v4.1-flash", AgentRouterSetup.select(models))
        }
    }

    @Test
    fun nvidiaPicksAChatModelAndLeavesTheOthers() {
        val names = listOf("nvidia/nemotron-3.5-embed-8b", "nvidia/llama-3.1-nemoguard-8b-topic-control", "nvidia/nvclip",
            "nvidia/nemotron-3.5-lightning-30b-a3b", "z-ai/glm-5.3-flash", "moonshotai/kimi-k3.1-pro", "bigcode/starcoder2-15b")
        assertEquals("nvidia/nemotron-3.5-lightning-30b-a3b", AgentRouterSetup.quick(names).first())
        assertEquals("moonshotai/kimi-k3.1-pro", AgentRouterSetup.capable(names).first())
        assertTrue(AgentRouterSetup.quick(names).none { "embed" in it || "guard" in it || "clip" in it })
        assertTrue(AgentRouterSetup.quick(listOf("nvidia/nvclip")).isEmpty())
        for (key in listOf("sk-example-key-for-tests", "nvapi-")) assertThrows(IllegalArgumentException::class.java) {
            AgentRouterSetup(nvidia = true).verify(key)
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
