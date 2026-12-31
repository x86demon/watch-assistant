package dev.watchvoice.assistant

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class GeminiTest {
    private val asked = ArrayList<Triple<String, String?, JSONObject>>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += Triple(request.path!!, request.getHeader("x-goog-api-key"), JSONObject(request.body.readUtf8()))
                return replies.removeFirst().let { (code, body) -> MockResponse().setResponseCode(code).setBody(body) }
            }
        }
        start()
    }
    private val gemini = Gemini("http://127.0.0.1:${server.port}", { LocalDateTime.of(2026, 12, 31, 9, 5) }, 1)
    @After fun stop() = server.shutdown()

    private fun ok(text: String) = 200 to """{"candidates":[{"content":{"parts":[{"text":"hm","thought":true},{"text":"$text"}],"role":"model"},"finishReason":"STOP"}]}"""
    private fun trouble(what: () -> Unit) = assertThrows(AskFailed::class.java) { what() }.trouble

    @Test fun question() {
        replies += ok("366 днів.")
        assertEquals("366 днів.", gemini.ask("key-1", listOf(Turn("Скільки днів у році?", "365.")), "А у високосному?"))
        val (path, key, body) = asked.single()
        assertEquals("/models/gemini-3.5-flash-lite:generateContent", path)
        assertEquals("key-1", key)
        val c = body.getJSONArray("contents")
        assertEquals(listOf("user Скільки днів у році?", "model 365.", "user А у високосному?"), (0 until c.length()).map { c.getJSONObject(it).run { getString("role") + " " + getJSONArray("parts").getJSONObject(0).getString("text") } })
        val rules = body.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(rules, "at most three" in rules && "Thursday, 31 December 2026, 09:05" in rules)
    }

    @Test fun troubles() {
        // As Google really answered a made-up key on 2026-12-31.
        replies += 400 to """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}"""
        assertEquals(Trouble.KEY, trouble { gemini.ask("x", emptyList(), "?") })
        replies += 429 to """{"error":{"status":"RESOURCE_EXHAUSTED"}}"""
        assertEquals(Trouble.LIMIT, trouble { gemini.ask("x", emptyList(), "?") })
        replies += 400 to """{"error":{"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}"""
        assertEquals(Trouble.REGION, trouble { gemini.ask("x", emptyList(), "?") })
        replies += 200 to """{"promptFeedback":{"blockReason":"SAFETY"}}"""
        assertEquals(Trouble.NO_ANSWER, trouble { gemini.ask("x", emptyList(), "?") })
        replies += 200 to "<html>"
        assertEquals(Trouble.OTHER, trouble { gemini.ask("x", emptyList(), "?") })
        assertEquals(Trouble.OFFLINE, trouble { Gemini("http://127.0.0.1:1").ask("x", emptyList(), "?") })
    }

    @Test fun busyOnce() {
        replies += 503 to "{}"; replies += ok("Так.")
        assertEquals("Так.", gemini.ask("x", emptyList(), "?"))
        replies += 503 to "{}"; replies += 503 to "{}"
        assertEquals(Trouble.BUSY, trouble { gemini.ask("x", emptyList(), "?") })
    }
}
