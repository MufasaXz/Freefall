package dev.mufasaxz.freefall.control

import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ModelPicksTest {
    @After fun clear() { ModelSession.current = null }

    @Test
    fun theBestOfferedModelsAreChosen() {
        fun ids(vararg names: String) = JSONArray(names.map { org.json.JSONObject().put("id", it) })
        assertEquals("gpt-6.1-terra", CloudVoice.selectOpenAI(ids("gpt-4o-mini", "gpt-6-luna", "gpt-6.1-terra")))
        assertEquals("gpt-5.4-mini", CloudVoice.selectOpenAI(ids("gpt-4o-mini", "gpt-5.4-mini")))
        assertEquals("gpt-6-luna", ModelPicks.light(ModelProvider.CHATGPT, listOf("gpt-6.2-sol", "gpt-6-luna")))
        assertEquals("claude-haiku-5-5", ModelPicks.light(ModelProvider.ANTHROPIC, listOf("claude-opus-5-6", "claude-haiku-5-5")))
        assertNull(ModelPicks.light(ModelProvider.DEEPSEEK, listOf("deepseek-flash")))
        val list = ModelPicks.sorted(listOf("gpt-5.4", "gpt-6-luna", "gpt-6.1-terra").map { ListedModel(it, it) })
        assertEquals(listOf("gpt-6.1-terra", "gpt-6-luna", "gpt-5.4"), list.map { it.id })
    }

    @Test
    fun theLightModelTakesStepsAndTheChosenOneRetries() {
        val config = PlannerConfig(ModelProvider.OPENAI.url, "gpt-6.1-terra", "sk-test-key-for-tests", provider = ModelProvider.OPENAI)
        val session = ModelSession(config, null).apply { homeRequests = true; lightModel = "gpt-6-luna" }
        ModelSession.current = session
        assertEquals("gpt-6-luna", session.stepRequest().model)
        assertEquals("gpt-6.1-terra", session.stepRequest(retrying = true).model)
        session.lightModel = null
        assertEquals("gpt-6.1-terra", session.stepRequest().model)
        assertFalse("Only a ChatGPT plan plans ahead", session.earlyPlanning)
    }
}
