package ua.pricefinder.bestbuy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ua.pricefinder.bestbuy.data.net.RateLimiter
import ua.pricefinder.bestbuy.data.sources.extractJsonObject
import ua.pricefinder.bestbuy.data.sources.intInParens
import ua.pricefinder.bestbuy.data.sources.parsePrice
import ua.pricefinder.bestbuy.data.sources.pricesIn

class ParsingTest {

    @Test fun prices() {
        assertEquals(34999.0, parsePrice("34 999 ₴")!!, 0.0)
        assertEquals(34999.0, parsePrice("34 999 ₴")!!, 0.0)
        assertEquals(34999.0, parsePrice("34999")!!, 0.0)
        assertEquals(39649.0, parsePrice("39649.00")!!, 0.0)
        assertEquals(1299.5, parsePrice("1 299,50 грн")!!, 0.0)
        assertEquals(12499.0, parsePrice("12.499 грн")!!, 0.0)
        assertEquals(6199.0, parsePrice("6 199 грн.")!!, 0.0)
        assertNull(parsePrice("Ціну уточнюйте"))
        assertNull(parsePrice("0 ₴"))
        assertNull(parsePrice(null))
    }

    @Test fun rangesGiveTheLowerBound() {
        assertEquals(33298.0, parsePrice("33 298 – 47 000 ₴")!!, 0.0)
        assertEquals(33975.0, parsePrice("33 975 ... 47 559 грн")!!, 0.0)
    }

    @Test fun allAmountsInText() {
        assertEquals(listOf(39309.0, 32758.0), pricesIn("39 309 ₴ 32 758 ₴ 328 бонусів Код: 494730"))
        assertTrue(pricesIn("Код: 494730").isEmpty())
    }

    @Test fun parens() {
        assertEquals(34, intInParens("Всі пропозиції (34)"))
        assertNull(intInParens("Залишити відгук"))
    }

    @Test fun embeddedJsonIsCutOutCorrectly() {
        val js = """window.A = 1; window.State = {"a":{"b":"}{\"x"},"c":[1,2,{"d":"e"}]}; window.B = {"z":1};"""
        assertEquals("""{"a":{"b":"}{\"x"},"c":[1,2,{"d":"e"}]}""", extractJsonObject(js, js.indexOf("window.State")))
        assertNull(extractJsonObject("no json here", 0))
        assertNull(extractJsonObject("{ \"unterminated\": 1", 0))
    }

    private object FakeSource : ua.pricefinder.bestbuy.data.sources.Source {
        override val id = "fake"
        override val name = "Fake"
        override val kind = ua.pricefinder.bestbuy.data.SourceKind.SHOP
        override suspend fun search(query: String, used: Boolean, env: ua.pricefinder.bestbuy.data.sources.SourceEnv, refurbished: Boolean) = emptyList<ua.pricefinder.bestbuy.data.Offer>()
    }

    private fun usedFlag(title: String) = ua.pricefinder.bestbuy.data.sources.offer(FakeSource, title, "https://x/1", 100.0).used

    @Test fun secondHandWordingMarksAnOfferAsUsed() {
        assertTrue(usedFlag("Смартфон Apple iPhone 15 128GB Green (MTP53) Б/В [173634]"))
        assertTrue(usedFlag("Б/В Apple iPhone 15 128Gb Pink (Це Ок)"))
        assertTrue(usedFlag("Apple iPhone 15 128GB Pink (MTP13) (Відновлений, Як новий)"))
        assertTrue(usedFlag("iPhone 13 б/у идеал"))
        assertTrue(usedFlag("Apple iPhone 14 Refurbished"))
        assertTrue(usedFlag("Ноутбук Lenovo уценка"))
        assertTrue(usedFlag("Мобільний телефон Apple iPhone 15 128GB eSIM Black (REF A) Ємність батареї 90%"))
    }

    @Test fun ordinaryTitlesAreNotMarkedUsed() {
        assertFalse(usedFlag("Смартфон Apple iPhone 15 128GB Black (MTP03)"))
        assertFalse(usedFlag("Бездзеркальний фотоапарат Sony Alpha A6400 Body"))
        assertFalse(usedFlag("Бутерброд-мейкер Tefal"))
        assertFalse(usedFlag("Focused Lens USB-C Hub"))
        assertFalse(usedFlag("Будильник Xiaomi"))
        assertFalse(usedFlag("Холодильник Bosch Refrigerator KGN39"))
    }

    @Test fun urlFragmentsAreDropped() {
        val o = ua.pricefinder.bestbuy.data.sources.offer(FakeSource, "x", "https://shop.ua/p1/#token=abc", 10.0)
        assertEquals("https://shop.ua/p1/", o.url)
    }

    @Before fun reset() = RateLimiter.resetForTests()

    @Test fun sameSiteIsLimitedToOneRequestPerSecond() {
        assertEquals(0L, RateLimiter.reserve("allo.ua", nowMs = 1_000))
        val second = RateLimiter.reserve("allo.ua", nowMs = 1_000)
        val third = RateLimiter.reserve("i.allo.ua", nowMs = 1_200) // sub-domain shares the budget
        assertTrue("second request waits at least 1 s", second >= 1_000)
        assertTrue("third request is at least 1 s after the second", (1_200 + third) - (1_000 + second) >= 1_000)
    }

    @Test fun differentSitesDoNotWaitForEachOther() {
        assertEquals(0L, RateLimiter.reserve("allo.ua", nowMs = 5_000))
        assertEquals(0L, RateLimiter.reserve("prom.ua", nowMs = 5_000))
        assertEquals(0L, RateLimiter.reserve("rozetka.com.ua", nowMs = 5_000))
    }

    @Test fun idleSiteIsNotDelayed() {
        RateLimiter.reserve("allo.ua", nowMs = 0)
        assertEquals(0L, RateLimiter.reserve("allo.ua", nowMs = 60_000))
    }

    @Test fun siteKeys() {
        assertEquals("allo.ua", RateLimiter.siteKey("i.allo.ua"))
        assertEquals("rozetka.com.ua", RateLimiter.siteKey("search.rozetka.com.ua"))
        assertEquals("rozetka.com.ua", RateLimiter.siteKey("xl-catalog-api.rozetka.com.ua"))
        assertEquals("olx.ua", RateLimiter.siteKey("www.olx.ua"))
        assertEquals("stls.store", RateLimiter.siteKey("cdn.stls.store"))
    }
}
