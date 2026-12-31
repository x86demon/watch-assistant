package dev.watchvoice.assistant

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class Turn(val question: String, val answer: String)

enum class Trouble { KEY, LIMIT, BUSY, OFFLINE, REGION, NO_ANSWER, OTHER }
class AskFailed(val trouble: Trouble, detail: String = "") : IOException("$trouble $detail")

/** The free Gemini API with the user's own key. generateContent keeps no conversation at Google, so the last questions go along each time. */
class Gemini(private val base: String = "https://generativelanguage.googleapis.com/v1beta", private val now: () -> LocalDateTime = LocalDateTime::now, private val pause: Long = 1000) {
    /** Blocks. Throws AskFailed. */
    fun ask(key: String, before: List<Turn>, question: String, longer: Boolean = false): String {
        val body = request(before, question, longer)
        return try { once(key, body) } catch (e: AskFailed) {
            if (e.trouble != Trouble.BUSY) throw e
            Thread.sleep(pause)
            once(key, body)
        }
    }

    private fun request(before: List<Turn>, question: String, longer: Boolean): String {
        fun says(role: String, text: String) = JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))
        val contents = JSONArray()
        for (t in before) contents.put(says("user", t.question)).put(says("model", t.answer))
        contents.put(says("user", question))
        val date = now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm", Locale.ENGLISH))
        val rules = "You answer questions that are spoken to a smartwatch and read on its small screen. Answer in the language of the question. " +
            "Give the answer first, in ${if (longer) "at most eight" else "at most three"} short sentences of plain text: no Markdown, lists, links or emoji. " +
            "The question comes from speech recognition and may contain mistakes: take the likeliest meaning. " +
            "You have no internet: when a question needs news, weather or other current facts, say briefly that you cannot know them. It is $date where the user is."
        return JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", rules))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 1000))
            .toString()
    }

    private fun once(key: String, body: String): String {
        val http = URL("$base/models/$MODEL:generateContent").openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 8000
            http.readTimeout = 15000
            http.requestMethod = "POST"
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            http.setRequestProperty("x-goog-api-key", key)
            val code = try {
                http.outputStream.use { it.write(body.toByteArray()) }
                http.responseCode
            } catch (e: IOException) { throw AskFailed(Trouble.OFFLINE) }
            val text = try { (if (code < 400) http.inputStream else http.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty() } catch (e: IOException) { throw AskFailed(Trouble.OFFLINE) }
            if (code != 200) throw AskFailed(trouble(code, text), "$code")
            return answer(text)
        } finally { http.disconnect() }
    }

    companion object {
        const val MODEL = "gemini-3.5-flash-lite"

        fun trouble(code: Int, body: String) = when {
            "location is not supported" in body -> Trouble.REGION
            "API_KEY" in body || "API key" in body || code == 401 || code == 403 -> Trouble.KEY
            code == 429 -> Trouble.LIMIT
            code >= 500 -> Trouble.BUSY
            else -> Trouble.OTHER
        }

        fun answer(body: String): String {
            val parts = try { JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") } catch (e: JSONException) { throw AskFailed(Trouble.OTHER) }
            val text = (0 until (parts?.length() ?: 0)).map { parts!!.getJSONObject(it) }.filterNot { it.optBoolean("thought") }.joinToString("") { it.optString("text") }
            return text.ifBlank { throw AskFailed(Trouble.NO_ANSWER) }
        }
    }
}
