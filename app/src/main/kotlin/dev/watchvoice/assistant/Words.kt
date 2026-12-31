package dev.watchvoice.assistant

/** What fits on the watch: plain text, and with its frame under the 3072 bytes that the watch takes. */
object Words {
    private const val MOST = 2400

    fun forWatch(text: String): String = cut(plain(text))

    fun plain(text: String) = text
        .replace(Regex("\\[([^\\]]+)]\\((?:[^()]|\\([^()]*\\))*\\)"), "$1")
        .replace(Regex("(?m)^\\s*(?:#{1,6}|[-*•]|>)\\s+"), "")
        .replace(Regex("\\*\\*|__|`+"), "")
        .replace(Regex("(?<![\\p{L}\\p{N}*])\\*(\\S(?:[^*\\n]*\\S)?)\\*(?![\\p{L}\\p{N}*])"), "$1")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex(" ?\\n\\s*"), "\n")
        .trim()

    /** At the end of a sentence when there is one in the second half, else at a word. */
    fun cut(text: String, most: Int = MOST): String {
        if (text.toByteArray().size <= most) return text
        var end = 0
        var bytes = 0
        while (end < text.length) {
            val n = Character.charCount(text.codePointAt(end))
            bytes += text.substring(end, end + n).toByteArray().size
            if (bytes > most - 3) break
            end += n
        }
        val part = text.substring(0, end)
        val sentence = Regex("[.!?…](?=\\s)").findAll(part).lastOrNull()?.range?.last ?: -1
        if (sentence > part.length / 2) return part.substring(0, sentence + 1)
        return part.substring(0, part.lastIndexOf(' ').takeIf { it > part.length / 2 } ?: part.length).trimEnd() + "…"
    }

    fun nothing(language: String) = pick(language, "Нічого не почув. Спробуйте ще раз.", "Ничего не услышал. Попробуйте ещё раз.", "I heard nothing. Please try again.")

    fun trouble(t: Trouble, language: String) = when (t) {
        Trouble.KEY -> pick(language, "Gemini не прийняв ключ. Перевірте його в телефоні.", "Gemini не принял ключ. Проверьте его в телефоне.", "Gemini refused the key. Check it on the phone.")
        Trouble.LIMIT -> pick(language, "Безкоштовний ліміт вичерпано. Спробуйте пізніше.", "Бесплатный лимит исчерпан. Попробуйте позже.", "The free limit is used up. Try again later.")
        Trouble.BUSY -> pick(language, "Gemini зараз перевантажений. Спробуйте ще раз.", "Gemini сейчас перегружен. Попробуйте ещё раз.", "Gemini is busy. Please try again.")
        Trouble.OFFLINE -> pick(language, "Немає зв'язку з інтернетом.", "Нет связи с интернетом.", "No internet connection.")
        Trouble.REGION -> pick(language, "Gemini не працює у вашій країні.", "Gemini не работает в вашей стране.", "Gemini does not work in your country.")
        Trouble.NO_ANSWER -> pick(language, "Gemini не дав відповіді.", "Gemini не дал ответа.", "Gemini gave no answer.")
        Trouble.OTHER -> pick(language, "Щось пішло не так.", "Что-то пошло не так.", "Something went wrong.")
    }

    private fun pick(language: String, uk: String, ru: String, en: String) = when (language) { "uk" -> uk; "ru" -> ru; else -> en }
}
