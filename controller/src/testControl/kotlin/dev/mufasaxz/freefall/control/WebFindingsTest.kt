package dev.mufasaxz.freefall.control

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WebFindingsTest {
    @Test
    fun supportsUseOnlyThePriceInTheCitedSegment() {
        val raw =
            JSONObject(
                """{"candidates":[{"content":{"parts":[{"text":"Earbuds INR 999. Other price INR 100."}]},"groundingMetadata":{"groundingChunks":[{"web":{"uri":"https://vertexaisearch.cloud.google.com/grounding-api-redirect/abc","title":"flipkart.com"}}],"groundingSupports":[{"segment":{"text":"Earbuds INR 999."},"groundingChunkIndices":[0]},{"segment":{"text":"Phantom INR 1."},"groundingChunkIndices":[0]}]}}]}"""
            )
        val result = WebFindings.parse(raw, CloudVoice.Provider.GEMINI)
        assertEquals("Earbuds INR 999.", result.lines.single().text)
        assertEquals("flipkart.com", result.lines.single().sources.single().host)
        assertEquals(
            "Buds 2+ (5.3)",
            CloudVoice.readMatch("```json\n{\"query\":\"Buds 2+ (5.3)\"}\n```")?.query,
        )
    }

    @Test
    fun publicSearchUsesOneMatchingProviderAndNoDeviceContext() {
        for (service in CloudVoice.Provider.entries) {
            val google = service == CloudVoice.Provider.GEMINI
            val model = if (google) "gemini-2.5-flash" else "gpt-5.4-mini"
            val token = if (google) "AIza-local-test-credential" else "sk-local-test-credential"
            val call = CloudVoice(service).researchRequest(token, model, "laptop")
            assertEquals(
                service.url + if (google) "interactions" else "responses",
                call.url.toString(),
            )
            val buffer = okio.Buffer()
            call.body!!.writeTo(buffer)
            val body = JSONObject(buffer.readUtf8())
            assertEquals("laptop", body.getString("input"))
            assertFalse(body.getBoolean("store"))
            assertFalse(body.toString().contains(token))
            assertEquals(
                if (google) "google_search" else "web_search",
                body.getJSONArray("tools").getJSONObject(0).getString("type"),
            )
        }
    }

    @Test
    fun keepCitedRowsOnlyAndRequireHttps() {
        for (service in CloudVoice.Provider.entries) {
            val google = service == CloudVoice.Provider.GEMINI
            val part =
                JSONObject(
                    """{"type":"text","text":"Price ₹850\nPrice ₹12\nUncited ₹40","annotations":[{"type":"url_citation","url":"https://www.flipkart.com/a","start_index":0,"end_index":10},{"type":"url_citation","url":"javascript:invalid","start_index":12,"end_index":18}]}"""
                )
            if (!google) part.put("type", "output_text")
            val blocks =
                JSONArray()
                    .put(
                        JSONObject()
                            .put("type", if (google) "model_output" else "message")
                            .put("content", JSONArray().put(part))
                    )
            if (google)
                blocks.put(
                    JSONObject(
                        """{"type":"google_search_result","result":[{"search_suggestions":"<div>query</div>"}]}"""
                    )
                )
            val findings =
                WebFindings.parse(
                    JSONObject().put(if (google) "steps" else "output", blocks),
                    service,
                )
            assertEquals("Price ₹850", findings.lines.single().text)
            assertEquals("flipkart.com", findings.lines.single().sources.single().host)
            assertEquals(google, findings.suggestions.isNotEmpty())
            val line = findings.lines.single()
            if (google)
                assertEquals("Price ₹850", line.claims?.get(line.sources.single())?.single())
            else assertNull(line.claims)
        }
        for (url in
            listOf(
                "intent://launch",
                "http://store.com/",
                "https://user@store.com/",
                "https://localhost/",
                "https://127.0.0.1/",
            )) assertNull(WebFindings.source(url))
    }
}
