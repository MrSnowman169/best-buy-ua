package ua.pricefinder.bestbuy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.pricefinder.bestbuy.data.Categories
import ua.pricefinder.bestbuy.data.Lang

class CategoriesTest {

    private fun detect(q: String) = Categories.detect(q)?.id
    private fun classify(t: String) = Categories.classify(t)?.id
    private fun cat(id: String) = Categories.byId(id)!!

    // ---- catalogue integrity ----

    @Test fun idsAreUniqueKebabCase() {
        val ids = Categories.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { Regex("[a-z0-9]+(-[a-z0-9]+)*").matches(it) })
    }

    @Test fun treeIsTwoLevelsWithValidParents() {
        val rootIds = Categories.roots.map { it.id }.toSet()
        assertTrue(Categories.roots.all { it.parentId == null })
        for (c in Categories.all) if (c.parentId != null) assertTrue(c.id, c.parentId in rootIds)
        assertEquals(Categories.roots, Categories.all.take(Categories.roots.size))
    }

    @Test fun catalogueIsBigEnough() {
        assertTrue(Categories.roots.size in 12..15)
        val leaves = Categories.all.size - Categories.roots.size
        assertTrue("leaves=$leaves", leaves in 120..160)
        for (r in Categories.roots) assertTrue(r.id, Categories.children(r.id).size >= 5)
    }

    @Test fun namesExistInBothLanguages() {
        for (c in Categories.all) {
            assertTrue(c.id, c.ru.isNotBlank() && c.uk.isNotBlank())
        }
        assertEquals("Телевизоры", Categories.name(cat("tvs"), Lang.RU))
        assertEquals("Телевізори", Categories.name(cat("tvs"), Lang.UK))
    }

    @Test fun byIdAndChildren() {
        assertNull(Categories.byId(null))
        assertNull(Categories.byId("no-such"))
        assertEquals("phones", cat("smartphones").parentId)
        assertTrue(cat("frying-pans") in Categories.children("kitchen"))
        assertTrue(Categories.children("smartphones").isEmpty())
    }

    // ---- detect ----

    @Test fun detectsTriggerWordsInQuery() {
        assertEquals("smartphones", detect("смартфон samsung"))
        assertEquals("smartphones", detect("телефон xiaomi"))
        assertEquals("tvs", detect("телевизор lg 55"))
        assertEquals("tvs", detect("телевізор samsung"))
        assertEquals("washing-machines", detect("стиральная машина"))
        assertEquals("washing-machines", detect("пральна машина bosch"))
        assertEquals("frying-pans", detect("сковорода tefal"))
        assertEquals("frying-pans", detect("сковородка 28 см"))
        assertEquals("hair-dryers", detect("фен dyson"))
        assertEquals("laptops", detect("ноутбук lenovo"))
        assertEquals("headphones", detect("навушники sony"))
        assertEquals("vacuum-cleaners", detect("пылесос"))
        assertEquals("vacuum-cleaners", detect("робот-пилосос xiaomi"))
    }

    @Test fun detectsMultiWordTriggers() {
        assertEquals("smartphones", detect("мобильный телефон"))
        assertEquals("smartphones", detect("мобільний телефон nokia"))
        assertEquals("feature-phones", detect("кнопочный телефон"))
        assertEquals("dishwashers", detect("посудомоечная машина"))
        assertEquals("sewing-machines", detect("швейная машина"))
        assertEquals("smartwatches", detect("смарт-часы"))
        assertEquals("watches", detect("часы casio"))
    }

    @Test fun detectsBrandLines() {
        assertEquals("smartphones", detect("iphone 15"))
        assertEquals("smartphones", detect("айфон 13"))
        assertEquals("smartphones", detect("samsung galaxy s24"))
        assertEquals("smartwatches", detect("galaxy watch 6"))
        assertEquals("tablets", detect("galaxy tab s9"))
        assertEquals("laptops", detect("macbook air m2"))
        assertEquals("consoles", detect("playstation 5"))
        assertEquals("headphones", detect("airpods pro"))
    }

    @Test fun detectIsNullWithoutTrigger() {
        assertNull(detect("samsung s24"))
        assertNull(detect("sony a6400"))
        assertNull(detect(""))
        assertNull(detect("   "))
    }

    // ---- classify ----

    @Test fun classifiesProducts() {
        assertEquals("monitors", classify("Монітор Samsung S24D300 24\" IPS"))
        assertEquals("smartphones", classify("Apple iPhone 15 128GB Black"))
        assertEquals("smartphones", classify("Смартфон Samsung Galaxy S24 8/256GB"))
        assertEquals("tvs", classify("Телевізор LG 55UR78006LK"))
        assertEquals("frying-pans", classify("Сковорода Tefal Unlimited 28 см"))
        assertEquals("washing-machines", classify("Пральна машина Bosch WAN28263UA"))
        assertEquals("hair-dryers", classify("Фен Dyson Supersonic HD15"))
        assertEquals("cameras", classify("Бездзеркальний фотоапарат Sony Alpha A6400 Kit"))
        assertEquals("drills", classify("Акумуляторна дриль-шуруповерт Makita DF333"))
        assertEquals("fridges", classify("Холодильник Samsung RB38"))
    }

    @Test fun accessoryNounFirstWins() {
        assertEquals("phone-cases", classify("Чохол для iPhone 15 силіконовий"))
        assertEquals("phone-cases", classify("Чехол для смартфона Samsung Galaxy S24"))
        assertEquals("phone-cases", classify("Захисне скло для Samsung Galaxy S24"))
        assertEquals("chargers-cables", classify("Кабель USB-C для ноутбука"))
        assertEquals("laptop-bags", classify("Сумка для ноутбука 15.6"))
        assertEquals("tv-accessories", classify("Пульт для телевизора Samsung"))
        assertEquals("car-interior", classify("Чехлы на сиденья универсальные"))
    }

    @Test fun productFirstBeatsLaterAccessory() {
        assertEquals("smartphones", classify("Смартфон Xiaomi Redmi Note 13 + чохол у подарунок"))
        assertEquals("smartphones", classify("Apple iPhone 15 128GB + захисне скло"))
        assertEquals("vacuum-cleaners", classify("Пилосос для дому Dyson V15"))
        assertEquals("tvs", classify("Телевизор Samsung с кронштейном"))
    }

    @Test fun wordsAfterForDoNotClassify() {
        assertNull(classify("Ремкомплект для смартфона"))
        assertNull(classify("Sony NP-FW50"))
        assertNull(classify(""))
    }

    @Test fun similarWordsAreNotConfused() {
        assertEquals("fitness-equipment", classify("Тренажер для спины"))
        assertEquals("weights", classify("Штанга 50 кг"))
        assertEquals("ovens", classify("Духовой шкаф Bosch"))
        assertEquals("perfume", classify("Духи Chanel"))
        assertEquals("household-chemicals", classify("Стиральный порошок Persil 5 кг"))
        assertEquals("powerbanks", classify("Зарядная станция EcoFlow River 2"))
    }

    // ---- matches ----

    @Test fun matchesSelectedLeaf() {
        val phones = cat("smartphones")
        assertTrue(Categories.matches(phones, "Apple iPhone 15 128GB"))
        assertFalse(Categories.matches(phones, "Чохол для iPhone 15"))
        assertFalse(Categories.matches(phones, "Телевізор LG 55"))
    }

    @Test fun matchesParentCategory() {
        val root = cat("phones")
        assertTrue(Categories.matches(root, "Apple iPhone 15 128GB"))
        assertTrue(Categories.matches(root, "Чохол для iPhone 15"))
        assertFalse(Categories.matches(root, "Сковорода Tefal 28 см"))
        assertTrue(Categories.matches(cat("kitchen"), "Сковорода Tefal 28 см"))
    }

    @Test fun unknownTitlesStayVisible() {
        assertTrue(Categories.matches(cat("smartphones"), "Sony NP-FW50"))
        assertTrue(Categories.matches(cat("kitchen"), "XJ-900 Pro Max"))
    }

    // ---- search ----

    @Test fun searchFindsByRussianAndUkrainianNames() {
        assertEquals("tvs", Categories.search("телевизоры").first().id)
        assertEquals("tvs", Categories.search("телевізор").first().id)
        assertEquals("frying-pans", Categories.search("сковородки").first().id)
        assertEquals("headphones", Categories.search("навушники").first().id)
        assertEquals("headphones", Categories.search("наушники").first().id)
        assertEquals("kitchen", Categories.search("товары для кухни").first().id)
        assertEquals("electronics", Categories.search("електроніка").first().id)
    }

    @Test fun searchToleratesTyposAndPrefixes() {
        assertEquals("tvs", Categories.search("телевизр").first().id)
        assertEquals("smartphones", Categories.search("смратфон").first().id)
        assertEquals("laptops", Categories.search("ноут").first().id)
        assertTrue(Categories.search("холодильнк").any { it.id == "fridges" })
    }

    @Test fun searchFindsBySynonyms() {
        assertTrue(Categories.search("iphone").any { it.id == "smartphones" })
        assertTrue(Categories.search("порохотяг").any { it.id == "vacuum-cleaners" })
        assertTrue(Categories.search("болгарка").any { it.id == "grinders" })
    }

    @Test fun searchEdgeCases() {
        assertEquals(Categories.all, Categories.search(""))
        assertTrue(Categories.search("щщщщщщ").isEmpty())
        assertNotNull(Categories.search("тв").firstOrNull())
    }

    @Test fun phoneFilmsGlassAndLaddersAreRecognised() {
        fun id(s: String) = Categories.classify(s)?.id
        assertEquals("phone-cases", id("Гідрогелева плівка Hydrogel Film для Vivo X300 FE, Матова"))
        assertEquals("phone-cases", id("Антишпигун плівка Kit Cut на екран Vivo X300, ANTI-SPY (160 мкм)"))
        assertEquals("phone-cases", id("Защитное стекло Super D на Vivo X300"))
        assertEquals("phone-cases", id("Tempered Glass 9H Samsung S24"))
        assertEquals("ladders", id("Драбина алюмінієва трисекційна VIVO X300 3x7 сходинок"))
        assertEquals("ladders", id("Стрем'янка сталева 3 сходинки"))
    }

    @Test fun wordsAfterNaAreNotTheProduct() {
        // "на iPhone" says what the sticker is for; it is not a phone.
        assertNull(Categories.classify("Наклейка на iPhone 15 карбон"))
        assertEquals("smartphones", Categories.classify("Смартфон Vivo X300 на 512 ГБ")?.id)
    }

    @Test fun typeWordDeepInTheTitleIsDescription() {
        assertNull(Categories.classify("ТОП!!! VIVO X300Pro, 12/256Гб BLACK, ТОП Флагман, кращий камерофон, Dimensity 9500, топовий процесор"))
        assertEquals("pc-components", Categories.classify("Процесор Intel Core i5-12400F")?.id)
        assertEquals(2, Categories.locate("Vivo x300 чехол")?.at)
    }
}
