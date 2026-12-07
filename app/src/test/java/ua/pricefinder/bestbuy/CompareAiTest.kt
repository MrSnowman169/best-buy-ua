package ua.pricefinder.bestbuy

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.pricefinder.bestbuy.data.Ai
import ua.pricefinder.bestbuy.data.AiBackend
import ua.pricefinder.bestbuy.data.AiKeys
import ua.pricefinder.bestbuy.data.AiProvider
import ua.pricefinder.bestbuy.data.ChatMessage
import ua.pricefinder.bestbuy.data.CompareInput
import ua.pricefinder.bestbuy.data.CompareRow
import ua.pricefinder.bestbuy.data.Condition
import ua.pricefinder.bestbuy.data.Lang

/** Everything around the assistant's comparison call: the prompt it gets and how its answer is read. */
class CompareAiTest {
    private class Fake(override val provider: AiProvider, private val reply: String) : AiBackend {
        var asked: String? = null
        override suspend fun validate(apiKey: String) = Unit
        override suspend fun complete(apiKey: String, system: String?, messages: List<ChatMessage>, json: Boolean, temperature: Double): String {
            asked = messages.last().text
            return reply
        }
    }

    private fun ai(reply: String): Pair<Ai, Fake> {
        val gemini = Fake(AiProvider.GEMINI, reply)
        return Ai(gemini, Fake(AiProvider.OPENROUTER, reply)) to gemini
    }

    private val items = listOf(
        CompareInput("vivo X300 16/512GB", 39999.0, "Rozetka", Condition.NEW, null, "Vivo X300 16/512Gb Phantom Black"),
        CompareInput("vivo X300 Pro 16/512GB", 52999.0, "Allo", Condition.USED, null, "Vivo X300 Pro (Global) 12/256Gb"),
    )
    private val rows = listOf(
        CompareRow("Виробник", listOf("VIVO", "VIVO")),
        CompareRow("Акумулятор", listOf("5360 мАг", "6510 мАг"), differs = true),
        CompareRow("Перископний", listOf("—", "200 Мп"), differs = false),
    )

    @Test fun verdictPromptCarriesWholeTableAndRules() {
        val (ai, _) = ai("{}")
        val p = ai.verdictPrompt(Lang.RU, items, rows, "Прайс Навігатор")
        assertTrue("0 | Виробник | VIVO | VIVO" in p)
        assertTrue("1 ≠ | Акумулятор | 5360 мАг | 6510 мАг" in p)
        assertTrue("2 | Перископний | — | 200 Мп" in p)
        assertTrue("1. vivo X300 16/512GB — 39999 UAH at Rozetka [catalogue entry: Vivo X300 16/512Gb Phantom Black]" in p)
        assertTrue("52999 UAH at Allo (used)" in p)
        assertTrue("in Russian" in p)
        assertTrue("only source of facts" in p)
        assertTrue("better in everything unless every differing row supports" in p)
        assertTrue("is unknown" in p)
        assertTrue("\"important\":[" in p && "\"pros\":[[" in p && "\"cons\":[[" in p)
    }

    @Test fun verdictIsParsedAndClamped() = runBlocking {
        val reply = """```json
            {"important":[1,2,1,99,-1,"x"],"pros":[["легче"],["батарея 6510 мАч против 5360 мАч","перископ 200 Мп"]],
             "cons":[["батарея меньше"],[]],"summary":" Pro лучше по камере и батарее, доплата 13 000 грн. "}
            ```"""
        val (ai, backend) = ai(reply)
        val answer = ai.verdict(AiKeys(gemini = "k"), Lang.RU, items, rows, "Прайс Навігатор")
        assertNotNull(answer)
        val v = answer!!.value
        assertEquals(AiProvider.GEMINI, answer.provider)
        assertEquals(listOf(1, 2), v.important)
        assertEquals(listOf(listOf("легче"), listOf("батарея 6510 мАч против 5360 мАч", "перископ 200 Мп")), v.pros)
        assertEquals(listOf(listOf("батарея меньше"), emptyList()), v.cons)
        assertEquals("Pro лучше по камере и батарее, доплата 13 000 грн.", v.summary)
        assertTrue(backend.asked!!.contains("ROWS (index | characteristic | product 1 | product 2)"))
    }

    @Test fun prosForWrongNumberOfProductsAreDropped() {
        val (ai, _) = ai("")
        val v = ai.parseVerdict("""{"pros":[["a"]],"cons":[["b"],["c"],["d"]],"summary":"s"}""", 3, 2)!!
        assertEquals(emptyList<List<String>>(), v.pros)
        assertEquals(emptyList<List<String>>(), v.cons)
        assertNull(ai.parseVerdict("""{"important":[0]}""", 3, 2))
        assertNull(ai.parseVerdict("no json here", 3, 2))
    }

    @Test fun modelBuiltTableStillParsesWithProsAndCons() {
        val (ai, _) = ai("")
        val c = ai.parseComparison(
            """{"rows":[{"name":"Діаметр","values":["28 см","28 см"]},{"name":"Покриття","values":["титан","—"]},
               {"name":"Зайве","values":["1"]},{"name":"Вага","values":["900 г","1,1 кг"]}],
               "pros":[["легша"],["товще дно"]],"cons":[[],["важча"]],"summary":"ok"}""",
            2,
        )!!
        assertEquals(listOf("Діаметр", "Покриття", "Вага"), c.rows.map { it.name })
        assertEquals(listOf(false, false, true), c.rows.map { it.differs })
        assertEquals(listOf(listOf("легша"), listOf("товще дно")), c.pros)
        assertNull(c.sheetSource)
        assertTrue(c.important.isEmpty())
    }

    @Test fun comparePromptUsesFactsAndSameRules() {
        val (ai, _) = ai("")
        val p = ai.comparePrompt(Lang.UK, listOf(items[0].copy(facts = "Екран: 6.31\""), items[1].copy(facts = null)))
        assertTrue("FACTS for product 1:\nЕкран: 6.31\"" in p)
        assertTrue("FACTS for product 2:\n(nothing could be read)" in p)
        assertTrue("in Ukrainian" in p)
        assertTrue("better in everything unless every differing row supports" in p)
    }
}
