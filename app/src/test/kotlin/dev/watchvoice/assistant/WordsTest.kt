package dev.watchvoice.assistant

import org.junit.Assert.*
import org.junit.Test

class WordsTest {
    @Test fun plain() {
        assertEquals("Київ is big.\nOne\nTwo", Words.forWatch("## **Київ** is *big*.\n\n- One\n* Two"))
        assertEquals("See Wiki and code.", Words.forWatch("See [Wiki](https://x.org/a_(b)) and `code`."))
        assertEquals("2*3*4 = 24, snake_case, -5 °C", Words.forWatch("2*3*4 = 24, snake_case, -5 °C"))
    }

    @Test fun long() {
        val s = Words.forWatch("Це речення має кілька слів. ".repeat(200))
        assertTrue(s.toByteArray().size <= 2400 && s.length > 1000 && s.endsWith("слів."))
        assertTrue(WatchLink.instruction(262, s).size < 3072)
        val one = Words.forWatch("слово ".repeat(1000))
        assertTrue(one.toByteArray().size <= 2400 && one.endsWith("слово…"))
        assertTrue(Words.forWatch("😀".repeat(1000)).let { it.toByteArray().size <= 2400 && it.endsWith("😀…") })
    }
}
