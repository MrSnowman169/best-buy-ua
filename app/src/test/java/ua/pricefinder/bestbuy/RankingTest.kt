package ua.pricefinder.bestbuy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.pricefinder.bestbuy.data.Filters
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.Ranking
import ua.pricefinder.bestbuy.data.SortMode

class RankingTest {

    private fun offer(title: String, price: Double, source: String = "s", inStock: Boolean = true, rating: Float? = null, reviews: Int? = null) =
        Offer(sourceId = source, sourceName = source, title = title, url = "https://x/$source/${title.hashCode()}/$price", price = price, inStock = inStock, rating = rating, reviews = reviews)

    // ---- relevance ----

    @Test fun exactModelMatches() {
        assertTrue(Ranking.relevance("sony a6400", "Бездзеркальний фотоапарат Sony Alpha A6400 Kit 16-50mm Black") >= 0.9f)
    }

    @Test fun modelWrittenApartStillMatches() {
        assertTrue(Ranking.relevance("sony a6400", "Цифровий фотоапарат Sony Alpha 6400 Body Black (ILCE6400B.CEC)") >= Ranking.MIN_RELEVANCE)
    }

    @Test fun otherModelNumberIsRejected() {
        assertEquals(0f, Ranking.relevance("sony a6400", "Фотоапарат Sony Alpha A6000 Kit 16-50mm"))
        assertEquals(0f, Ranking.relevance("iphone 15", "Apple iPhone 13 128GB Midnight"))
        assertEquals(0f, Ranking.relevance("iphone 15", "Apple iPhone 150 чохол"))
    }

    @Test fun sameNumberUnderAnotherLetterIsRejected() {
        assertEquals(0f, Ranking.relevance("samsung s24", "Смартфон Samsung Galaxy A24 6/128GB"))
        assertTrue(Ranking.relevance("samsung s24", "Смартфон Samsung Galaxy S24 8/256GB") >= 0.9f)
    }

    @Test fun clonesWithLookalikeModelNamesAreRejected() {
        assertEquals(0f, Ranking.relevance("iphone 15", "IPhone I15 PRO МАХ 7.6 ЕКРАН 2 SIM 5G, ПАМ'ЯТЬ 12/512 ГБ"))
        assertTrue(Ranking.relevance("iphone 15", "Смартфон Apple iPhone15 128GB") >= 0.9f)
        assertTrue(Ranking.relevance("rtx 4070", "Відеокарта MSI GeForce RTX4070 Ventus 12G") >= 0.9f)
        assertTrue(Ranking.relevance("iphone 15 256", "Apple iPhone 15 256GB Black") >= 0.9f)
        assertTrue(Ranking.relevance("sony 6400", "Sony Alpha (ILCE6400B.CEC)") >= 0.9f)
    }

    @Test fun longerModelNamesAreDifferentProducts() {
        assertEquals(0f, Ranking.relevance("samsung s24", "Монітор Samsung S24DG300EI (LS24DG300EIXUA)"))
        assertEquals(0f, Ranking.relevance("samsung s24", "Samsung S24D400 (LS24D400G)"))
        assertTrue(Ranking.relevance("samsung s24", "Samsung Galaxy S24 8/128GB Onyx Black (SM-S921BZKD)") >= 0.9f)
        assertTrue(Ranking.relevance("samsung s24", "Смартфон Samsung Galaxy S24 FE 8/128GB Blue") >= 0.9f)
        assertTrue(Ranking.relevance("sony wh-1000xm5", "Навушники Sony WH-1000XM5 Black") >= 0.9f)
        assertEquals(0f, Ranking.relevance("sony wh-1000xm5", "Навушники Sony WH-1000XM4 Black"))
        assertTrue(Ranking.relevance("iphone15", "Apple iPhone 15 128GB") >= 0.9f)
    }

    @Test fun multiSizeListingsAndPartsAreFiltered() {
        assertTrue(Ranking.isAccessory("телевизор samsung 55", "Телевизор Samsung Smart TV 22 24 32 34 42 43 50 55 дюймов WiFi"))
        assertFalse(Ranking.isAccessory("телевизор samsung 55", "Телевізор Samsung Crystal U8072H 55\" LED UHD 4K (UE55U8072H)"))
        assertTrue(Ranking.isAccessory("dyson v15", "Корпус з двигуном та циклоном Dyson V15 (SV22), жовтий"))
        assertFalse(Ranking.isAccessory("dyson v15", "Пилосос Dyson V15 Origin Nickel/Red (490720-01)"))
    }

    @Test fun fakesAndBrokenItemsAreFiltered() {
        assertTrue(Ranking.isAccessory("samsung s24", "Підробка Samsung s24 Ultra"))
        assertTrue(Ranking.isAccessory("iphone 15", "Iphone 15 black icloud"))
        assertTrue(Ranking.isAccessory("iphone 15", "iPhone 15 на запчасти, разбит экран"))
        assertTrue(Ranking.isAccessory("iphone 15", "Муляж iPhone 15 Pro Max"))
        assertFalse(Ranking.isAccessory("муляж iphone 15", "Муляж iPhone 15 Pro Max"))
        assertFalse(Ranking.isAccessory("iphone 15", "Apple iPhone 15 128GB оригинал"))
    }

    @Test fun russianQueryMatchesUkrainianTitle() {
        assertTrue(Ranking.relevance("пылесос samsung", "Пилосос Samsung VC07M25E0WR") >= 0.9f)
        assertTrue(Ranking.relevance("наушники sony", "Навушники Sony WH-1000XM5 Black") >= 0.9f)
        assertTrue(Ranking.relevance("часы casio", "Годинник Casio G-Shock GA-2100") >= 0.9f)
        assertTrue(Ranking.relevance("камера sony a6400", "Фотоапарат Sony Alpha A6400 Body") >= 0.9f)
    }

    @Test fun cyrillicBrandIsUnderstood() {
        assertTrue(Ranking.relevance("айфон 15", "Apple iPhone 15 128GB Black") >= 0.9f)
    }

    @Test fun latinNamesAreNotFuzzyMatched() {
        assertTrue(Ranking.relevance("ipad", "Apple iPod Touch 32GB") < Ranking.MIN_RELEVANCE)
    }

    @Test fun inflectedWordsMatch() {
        assertTrue(Ranking.relevance("камера", "Камеры видеонаблюдения Hikvision") >= 0.9f)
    }

    // ---- accessories ----

    @Test fun accessoriesAreDetected() {
        val q = "sony a6400"
        assertTrue(Ranking.isAccessory(q, "Клітка Puluz PU3020B для фотоапаратів Sony A6000 A6300 A6400"))
        assertTrue(Ranking.isAccessory(q, "USB адаптер питания AC-PW20 для (A6000, A6400, A6300, A6500) вместо аккумулятора NP-FW50 Sony"))
        assertTrue(Ranking.isAccessory(q, "Чехол для камеры Sony A6400 кожаный"))
        assertTrue(Ranking.isAccessory(q, "Sony battery NP-FW50 for A6400"))
        assertTrue(Ranking.isAccessory(q, "Захисне скло Sony A6400"))
        assertTrue(Ranking.isAccessory("iphone 15", "Чохол силіконовий для Apple iPhone 15 Black"))
        assertTrue(Ranking.isAccessory("iphone 15", "Захисне скло Apple iPhone 15"))
        assertTrue(Ranking.isAccessory("пылесос samsung", "Фильтр для пылесоса Samsung VC07"))
    }

    @Test fun realProductsAreNotAccessories() {
        assertFalse(Ranking.isAccessory("sony a6400", "Бездзеркальний фотоапарат Sony Alpha A6400 Kit 16-50mm Black (ILCE6400LB.CEC)"))
        assertFalse(Ranking.isAccessory("sony a6400", "Sony Alpha A6400 body + чохол у подарунок"))
        assertFalse(Ranking.isAccessory("iphone 15", "Смартфон Apple iPhone 15 128GB Black (MTP03)"))
        assertFalse(Ranking.isAccessory("пылесос samsung", "Пилосос для дому Samsung VC07M25E0WR"))
        assertFalse(Ranking.isAccessory("nokia 105", "Мобільний телефон кнопковий Nokia 105 Dual Sim"))
        assertFalse(Ranking.isAccessory("чайник tefal", "Чайник стеклянный Tefal KI772D"))
    }

    @Test fun searchingForAnAccessoryDisablesTheFilter() {
        assertFalse(Ranking.isAccessory("чехол iphone 15", "Чохол силіконовий для Apple iPhone 15 Black"))
        assertFalse(Ranking.isAccessory("зарядка samsung", "Зарядний пристрій Samsung 25W"))
    }

    // ---- pipeline ----

    private val cameraOffers = listOf(
        offer("Фотоапарат Sony Alpha A6400 Body Black", 32399.0, "allo"),
        offer("Фотоапарат Sony Alpha A6400 Kit 16-50mm", 38909.0, "allo"),
        offer("Фотоапарат Sony Alpha A6400 Kit 18-135mm", 53097.0, "allo", inStock = false),
        offer("Sony Alpha A6400 Body", 33298.0, "hotline"),
        offer("Sony Alpha a6400 body Black", 34999.0, "foxtrot"),
        offer("Фотоапарат Sony A6400 kit", 41699.0, "prom", rating = 4.6f, reviews = 50),
        offer("Фотоапарат Sony A6400 body", 36000.0, "prom", rating = 5f, reviews = 1),
        offer("Клітка Puluz для фотоапаратів Sony A6000 A6300 A6400", 5400.0, "epicentr"),
        offer("USB адаптер питания для A6400 Sony", 1275.0, "kasta"),
        offer("Sony A6400 dummy NP-FW50", 900.0, "prom"),
        offer("Фотоапарат Sony Alpha A6000 Kit", 21000.0, "allo"),
    )

    @Test fun topIsCheapestRealProductsFirst() {
        val top = Ranking.top(Ranking.annotate("sony a6400", cameraOffers), Filters())
        assertEquals(32399.0, top.first().price, 0.0)
        assertTrue(top.zipWithNext().all { (a, b) -> a.price <= b.price })
        assertTrue(top.none { it.title.contains("Клітка") || it.title.contains("адаптер") })
        assertTrue("wrong model must not appear", top.none { it.title.contains("A6000 Kit") })
        assertTrue("out of stock hidden by default", top.all { it.inStock })
    }

    @Test fun suspiciouslyCheapOfferIsTreatedAsAccessory() {
        val annotated = Ranking.annotate("sony a6400", cameraOffers)
        assertTrue(annotated.first { it.price == 900.0 }.accessory)
    }

    @Test fun filtersCanBeSwitchedOff() {
        val annotated = Ranking.annotate("sony a6400", cameraOffers)
        val all = Ranking.top(annotated, Filters(hideAccessories = false, hideOutOfStock = false))
        assertTrue(all.any { it.title.contains("Клітка") })
        assertTrue(all.any { !it.inStock })
        assertTrue("out-of-stock goes last", !all.last().inStock)
    }

    @Test fun atMostThreeOffersPerSite() {
        val many = (1..8).map { offer("Sony A6400 body v$it", 30000.0 + it, "prom") } + offer("Sony A6400 body", 39000.0, "allo")
        val top = Ranking.top(Ranking.annotate("sony a6400", many), Filters())
        assertEquals(Ranking.PER_SOURCE_LIMIT, top.count { it.sourceId == "prom" })
        assertTrue(top.any { it.sourceId == "allo" })
    }

    @Test fun neverMoreThanTen() {
        val many = (1..40).map { offer("Sony A6400 body", 30000.0 + it, "s$it") }
        assertEquals(10, Ranking.top(Ranking.annotate("sony a6400", many), Filters()).size)
    }

    @Test fun sortByReviewsPrefersProvenSellers() {
        val top = Ranking.top(Ranking.annotate("sony a6400", cameraOffers), Filters(sort = SortMode.SELLER_REVIEWS))
        // 4.6 from 50 reviews beats 5.0 from a single review.
        assertEquals(41699.0, top.first().price, 0.0)
    }

    @Test fun accessoryFlagsAreDroppedWhenTheyWouldHideEverything() {
        val cartridges = (1..6).map { offer("Картридж HP 106A (W1106A) v$it", 2000.0 + it, "s$it") }
        val top = Ranking.top(Ranking.annotate("hp 106a", cartridges), Filters())
        assertEquals(6, top.size)
    }

    @Test fun aiVerdictOverridesHeuristics() {
        val o = offer("Sony A6400 dummy NP-FW50", 30000.0)
        val real = offer("Камера бездзеркальна ILCE-6400", 31000.0)
        val annotated = Ranking.annotate("sony a6400", listOf(o, real), aiVerdict = mapOf(o.url to false, real.url to true))
        assertTrue(annotated.first { it.url == o.url }.accessory)
        assertTrue(annotated.first { it.url == real.url }.relevance >= 0.9f)
    }

    @Test fun unmatchedResultsAreStillShownRatherThanNothing() {
        val odd = listOf(offer("Щось зовсім інше", 100.0), offer("Ще щось", 200.0))
        assertEquals(2, Ranking.top(Ranking.annotate("абракадабра", odd), Filters()).size)
    }
}
