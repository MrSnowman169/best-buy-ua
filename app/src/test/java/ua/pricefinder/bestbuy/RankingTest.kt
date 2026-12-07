package ua.pricefinder.bestbuy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.pricefinder.bestbuy.data.Filters
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.Ranking
import ua.pricefinder.bestbuy.data.Categories
import ua.pricefinder.bestbuy.data.SortMode
import ua.pricefinder.bestbuy.data.TopOptions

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

    // ---- "vivo x300": only phones, no films, cases or ladders (titles from Prom, OLX, Allo, Epicentr) ----

    private val vivoPhones = listOf(
        "Смартфон Vivo X300 16GB/512GB, чорний (CIKK/0182)",
        "Мобільний телефон Vivo X300 Pro 16 ГБ/512 ГБ 6,78\" Phantom Black",
        "Смартфон vivo X300 FE 12/512GB Cool Purple (Global), 5G, 6.31\"AMOLED",
        "Смартфон VIVO X300 5G 16/512 Гб NFC Phantom Black (2937637790)",
        "Смартфон Vivo X300 Ultra 12/256GB White (Asian Version) (NFC, Play Market, GApps)",
        "Смартфон Vivo X300 Pro 16/512GB DualSIM, коричневий",
        "Смартфон Vivo X300 12/256Gb Чорний наявний (CN)",
        "Смартфон VIVO X300 Ultra 1TB + KIT, 16 ГБ, чорний",
        "Vivo X300 Pro 16/512GB Запакован",
        "Vivo X300,  12/256, black",
        "VIVO X300 Віво Х300 16/512 12/256",
        "ТОП!!! VIVO X300Pro, 12/256Гб BLACK, ТОП Флагман, кращий камерофон, Dimensity 9500, топовий процесор",
    )
    private val vivoAccessories = listOf(
        "Плівка для Vivo X300 комплект: для передньої і задньої панелі поліуретанова SoftGlass",
        "Посилена плівка для Vivo X300 Гідрогелева з фільтром синього світла Anti-Blue Ray Film",
        "Гідрогелева плівка Kit Cut на екран Vivo X300, B-grade (140 мкм)",
        "Антишпигун плівка Kit Cut на екран Vivo X300, ANTI-SPY (160 мкм)",
        "Захисна плівка Smart Devil для Vivo X300",
        "Скло для VIVO X300 PRO, + захист камери, комплект фронтальне + на камеру",
        "Защитное стекло Super D на Vivo X300 качественное прочное на весь экран",
        "vivo x300 захисне скло на екран та камеру",
        "Карбоновий чохол Magnetic на Vivo X300 Pro Ultra IQOO",
        "Чохли на телефон Vivo x300",
        "Vivo x300 pro чехол",
        "чехол vivo x300 pro",
        "Наклейка на Vivo X300 Pro карбон",
        "Photographer Kit для VIVO X300 Pro, набір для професійної фотографії",
    )
    /** The X300 itself: Pro, FE and Ultra are other phones and give way when the X300 is on sale. */
    private val vivoPlain get() = vivoPhones.filterNot { Regex("""(?i)x300\s?(pro|fe|ultra)""").containsMatchIn(it) }
    private val vivoStrangers = listOf("Драбина алюмінієва трисекційна VIVO X300 3x7 сходинок")

    private fun vivoOffers(): List<Offer> {
        var i = 0
        // Cheapest first is what the user sees, so the junk is priced below the phones.
        return vivoStrangers.map { offer(it, 900.0 + i, "s${i++ % 8}") } +
            vivoAccessories.map { offer(it, 150.0 + i, "s${i++ % 8}") } +
            vivoPhones.map { offer(it, 38000.0 + i * 100, "s${i++ % 8}") }
    }

    @Test fun vivoPhoneAccessoriesAreAllFlagged() {
        for (t in vivoAccessories) assertTrue(t, Ranking.isAccessory("vivo x300", t))
        for (t in vivoPhones) assertFalse(t, Ranking.isAccessory("vivo x300", t))
        // A phone sold with a gift is still the phone.
        assertFalse(Ranking.isAccessory("vivo x300", "Vivo X300 Pro + чохол у подарунок"))
        assertFalse(Ranking.isAccessory("vivo x300", "Смартфон Vivo X300 на 512 ГБ чорний"))
    }

    @Test fun vivoSearchWithoutCategoryShowsOnlyPhones() {
        val top = Ranking.top(Ranking.annotate("vivo x300", vivoOffers()), Filters(), TopOptions(size = 50))
        assertEquals(vivoPlain.toSet(), top.map { it.title }.toSet())
    }

    @Test fun ladderIsNotRelevantEvenWithAccessoriesShown() {
        val top = Ranking.top(Ranking.annotate("vivo x300", vivoOffers()), Filters(hideAccessories = false), TopOptions(size = 50))
        assertTrue(top.none { it.title in vivoStrangers })
    }

    @Test fun vivoSearchWithSmartphoneCategoryShowsOnlyPhones() {
        val annotated = Ranking.annotate("vivo x300", vivoOffers())
        val phones = Categories.byId("smartphones")!!
        for (picked in listOf(false, true)) for (hide in listOf(true, false)) {
            val top = Ranking.top(annotated, Filters(hideAccessories = hide), TopOptions(size = 50, category = phones, categoryPicked = picked))
            assertEquals("picked=$picked hide=$hide", vivoPlain.toSet(), top.map { it.title }.toSet())
        }
    }

    @Test fun aiCannotCallAnObviousAccessoryTheProduct() {
        val offers = vivoOffers()
        val film = offers.first { it.title.startsWith("Плівка для Vivo X300") }
        val annotated = Ranking.annotate("vivo x300", offers, aiVerdict = mapOf(film.url to true))
        assertTrue(annotated.first { it.url == film.url }.accessory)
    }

    @Test fun categoryFilterDropsUnknownTitlesThatOnlyHalfMatch() {
        val offers = vivoPhones.take(3).mapIndexed { i, t -> offer(t, 38000.0 + i, "s$i") } + offer("Модуль X300 універсальний", 500.0, "s7")
        val top = Ranking.top(Ranking.annotate("vivo x300", offers), Filters(hideAccessories = false), TopOptions(category = Categories.byId("smartphones")))
        assertEquals(3, top.size)
    }

    @Test fun queryNamingAnotherTypeIsNotOverruledByTheMajority() {
        val offers = (1..6).map { offer("Смартфон Samsung Galaxy S24 8/256 v$it", 30000.0 + it, "s$it") } +
            offer("Навушники Samsung Galaxy Buds S24 Edition", 29000.0, "s7")
        val top = Ranking.top(Ranking.annotate("навушники samsung s24", offers), Filters(), TopOptions(size = 50))
        assertTrue(top.any { it.title.startsWith("Навушники") })
    }

    @Test fun typeWordAfterTheProductNameIsOnlyADescription() {
        val offers = (1..5).map { offer("Смартфон Samsung Galaxy S24 8/256 v$it", 30000.0 + it, "s$it") } +
            offer("Samsung S24 12/256 навушники не входять", 41000.0, "s7")
        val top = Ranking.top(Ranking.annotate("samsung s24", offers), Filters(), TopOptions(size = 50))
        assertEquals(6, top.size)
    }

    // ---- the same rules on other kinds of products (titles from Prom, OLX, Allo, Epicentr) ----

    private fun flagged(query: String, vararg titles: String) { for (t in titles) assertTrue("$query: $t", Ranking.isAccessory(query, t)) }
    private fun clean(query: String, vararg titles: String) { for (t in titles) assertFalse("$query: $t", Ranking.isAccessory(query, t)) }

    @Test fun specificationsAreNotSizeOrModelLists() {
        clean("iphone 16", "Apple iPhone 16 Pro Max 256GB Desert Titanium eSIM б/у C+, аккумулятор 80 89%, гарантия 12 мес")
        clean("ноутбук lenovo ideapad slim 3", "Ноутбук Lenovo IdeaPad Slim 3 15AMN8, AMD Ryzen 5 40 до 4.3 ГГц, 15.6\" Full HD, 8 ГБ, 512 ГБ")
        clean("nothing phone 3a", "Смартфон Nothing Phone (3a) Pro 12/256GB Gray, NFC, 50+50+8/50Мп, Snapdragon 7s Gen 3, AMOLED 6.77\", 5000mAh")
        flagged("телевизор samsung 55", "Телевизор Samsung Smart TV 22 24 32 34 42 43 50 55 дюймов WiFi", "Телевізор Samsung 4K Smart TV T2 55 50 45 42 34 32")
    }

    @Test fun productNamedFirstIsNotAnAccessoryOfItself() {
        clean(
            "сковорода tefal 28",
            "Сковорода з кришкою Tefal Day by Day, 28см, чорний (B5580623UA)",
            "Tefal сковорода для млинців 28см, нова, made in France",
            "Сковорода WOK із кришкою Tefal Emotion+ Power 28 см E3411655",
        )
        flagged("сковорода tefal 28", "Кришка Tefal 28см. Оригінал", "Універсальна кришка Tefal 28см для сковороди/каструлі Скло (28097712)")
        clean(
            "шуруповерт makita ddf485",
            "Акумуляторна дриль-шуруповерт Makita DDF485RFJ",
            "Акумуляторний дриль-шуруповерт Makita DDF485Z DDF485Z 18V без акумулятора, без зарядного пристрою",
        )
        flagged("шуруповерт makita ddf485", "Редуктор для шуруповерту Makita DDF485 (127324-0)", "Корпус для шуруповерту Makita DDF485 (183K32-9)")
    }

    @Test fun partsMadeForTheAskedProductAreAccessories() {
        flagged(
            "стиральная машина bosch",
            "Bosch клапан подачі води (3/90) для пральної машини",
            "Манжета люка для пральної машини Bosch 00361127",
            "Кнопка увімкнення пральної машини Bosch",
            "Крестовина на стиральную машинку bosch",
        )
        clean("стиральная машина bosch", "Пральна машина Bosch WAN28263UA", "Стиральная машина Bosch Serie 4 для дома 8 кг")
        flagged("фен dyson supersonic", "Насадки для фена dyson supersonic", "Настінний тримач для фена Dyson Supersonic", "Чохол Maxpro для фена Dyson Supersonic DY75 рожевий")
        flagged("playstation 5", "Ігри для PlayStation 5", "HDMI роз'єм для PlayStation 5 Original/Slim/Pro")
        flagged("samsung a56", "Samsung S24 Ultra/S25 Ultra S24/25 A56 Військовий UAG чохол", "Дисплей Samsung Galaxy A56 SM-A566 OR 100% (Service Pack) без рамки Black")
        flagged("xiaomi redmi buds 6", "Комплект амбушур для Xiaomi Redmi Buds 6 Play / 8 / 8 Lite", "Чохол для навушників xiaomi redmi buds 6 active")
        flagged("garmin fenix 8", "Garmin fenix 8 47мм,51мм Solar Amoled защита корпуса стекло + заглушка")
        clean("фен dyson supersonic", "Фен Dyson Supersonic з чохлом + безкоштовна доставка!")
    }

    @Test fun onlyAccessoriesFoundMeansNothingToShow() {
        // No "Tecno Camon 40" phone was on sale: cases and screens must not be shown as if they were phones.
        val offers = listOf(
            "Захист екрана TECNO Camon 40", "Дисплей tecno camon 40", "Чохол для Tecno Camon 40 Pro", "Скло захисне Tecno Camon 40",
            "Чохол книжка Tecno Camon 40", "Плівка гідрогелева Tecno Camon 40", "Бампер Tecno Camon 40", "Накладка Tecno Camon 40",
        ).mapIndexed { i, t -> offer(t, 200.0 + i, "s$i") }
        assertTrue(Ranking.top(Ranking.annotate("tecno camon 40", offers), Filters()).none { !it.title.startsWith("Дисплей") && !it.title.startsWith("Захист") })
        assertEquals(8, Ranking.top(Ranking.annotate("tecno camon 40", offers), Filters(hideAccessories = false)).size)
    }

    @Test fun secondReadingOfTheQueryIsNotAStray() {
        // The catalogue files "Годинник" and "Смарт-годинник" in different sections; both are the watch.
        val offers = (1..8).map { offer("Смарт-годинник Garmin Fenix 8 47mm AMOLED v$it", 40000.0 + it, "s$it") } +
            (1..3).map { offer("Годинник Garmin Fenix 8 Solar 51 мм Sapphire v$it", 41000.0 + it, "t$it") } +
            offer("Іграшковий годинник дитячий Garmin Fenix 8 стиль", 39000.0, "u1")
        val top = Ranking.top(Ranking.annotate("garmin fenix 8", offers), Filters(), TopOptions(size = 50))
        assertEquals(3, top.count { it.title.startsWith("Годинник") })
    }

    @Test fun accessoriesOfAnotherKindStayVisibleWhenAccessoriesAreShown() {
        val offers = (1..6).map { offer("Навушники Sony WH-1000XM5 Black v$it", 12000.0 + it, "s$it") } +
            offer("Чохол Sony WH-1000XM2 WH-1000XM3 WH-1000XM4 WH-1000XM5", 400.0, "s7") +
            offer("Xiaomi redmi 5 Sony WH-1000XM5 в комплекті", 12500.0, "s8")
        val annotated = Ranking.annotate("sony wh-1000xm5", offers)
        assertEquals(6, Ranking.top(annotated, Filters(), TopOptions(size = 50)).count { it.title.startsWith("Навушники") })
        assertTrue(Ranking.top(annotated, Filters(hideAccessories = false), TopOptions(size = 50)).any { it.title.startsWith("Чохол") })
        // A brand line ("redmi") before the model is only a hint, not another product type.
        assertTrue(annotated.first { it.title.startsWith("Xiaomi") }.relevance >= Ranking.MIN_RELEVANCE)
    }

    @Test
    fun `a size is not a model`() {
        assertEquals(0f, Ranking.relevance("vivo x300", "Terma Vivo 670x300 (WGVOV067030)"))
        assertEquals(0f, Ranking.relevance("vivo x300", "Рушникосушка Terma Vivo 300x910"))
        assertTrue(Ranking.relevance("vivo x300", "Смартфон Vivo X300 12/256Gb") >= 1f)
        assertTrue(Ranking.relevance("sony a6400", "Sony Alpha 6400 Body") > 0.5f)
    }

    @Test
    fun `a model code is matched whole`() {
        assertEquals(0f, Ranking.relevance("xiaomi 15t", "XIAOMI Smart TV 55 4K Android 15"))
        assertTrue(Ranking.relevance("xiaomi 15t", "Xiaomi 15T 12/512Gb Black") >= 1f)
        assertTrue(Ranking.relevance("sony wh-1000xm5", "Sony WF-1000XM5 Silver (WF1000XM5S.CE7)") < Ranking.MIN_RELEVANCE)
        assertTrue(Ranking.relevance("sony wh-1000xm5", "Навушники Sony WH-1000XM5 Black (WH1000XM5B.CE7)") >= 1f)
        assertTrue(Ranking.relevance("sony wh-1000xm5", "Sony Noise Cancelling WH1000XM5 Black") >= 1f)
        assertTrue(Ranking.relevance("macbook air m4", "Ноутбук Apple MacBook Air 13 M5 A3449 Sky Blue (MDHH4UA/A)") < Ranking.MIN_RELEVANCE)
        assertTrue(Ranking.relevance("macbook air m4", "Ноутбук Apple MacBook Air 13 M4 16/256GB (MW123UA/A)") >= 1f)
        assertTrue(Ranking.relevance("samsung s24", "Samsung Galaxy A 24 6/128") < Ranking.MIN_RELEVANCE)
        assertEquals(0f, Ranking.relevance("lg oled c4 55", "Телевізор LG AI B6 55 OLED 4K (OLED55B6) EU"))
        assertTrue(Ranking.relevance("lg oled c4 55", "Телевізор LG OLED55C4 4K") >= 0.5f)
    }

    @Test
    fun `siblings of the asked model are left out when the model itself is on sale`() {
        fun offer(i: Int, title: String, price: Double) = Offer(sourceId = "s$i", sourceName = "s", title = title, price = price, url = "u$i")
        val offers = listOf(
            offer(1, "Samsung Galaxy S25 12/256GB Navy", 30000.0), offer(2, "Смартфон Samsung Galaxy S25 12/256 Silver", 31000.0),
            offer(3, "Samsung S25 12/128", 29000.0), offer(4, "Samsung Galaxy S25 Ultra 12/256GB", 45000.0),
            offer(5, "Samsung Galaxy S25 FE 8/128GB", 23000.0), offer(6, "Samsung Galaxy S25FE 8/256", 24000.0),
        )
        val kept = Ranking.annotate("samsung s25", offers).filter { it.relevance >= Ranking.MIN_RELEVANCE }.map { it.url }
        assertEquals(listOf("u1", "u2", "u3"), kept)
        val ultra = Ranking.annotate("samsung s25 ultra", offers).filter { it.relevance >= Ranking.MIN_RELEVANCE }.map { it.url }
        assertTrue("u4" in ultra)
        val phones = (1..4).map { offer(10 + it, "Apple iPhone 16 128GB v$it", 38000.0 + it) } + offer(20, "Apple iPhone 16e 128Gb White", 24000.0)
        assertTrue(Ranking.annotate("iphone 16", phones).first { it.url == "u20" }.relevance < Ranking.MIN_RELEVANCE)
        assertTrue(Ranking.isAccessory("lg oled c4 55", "LED підсвітка TV LG 55 L55M6"))
        // Nothing but siblings on sale: they stay.
        val only = Ranking.annotate("samsung s25", offers.drop(3)).filter { it.relevance >= Ranking.MIN_RELEVANCE }
        assertEquals(3, only.size)
    }

    @Test
    fun `a generation number belongs to the word before it`() {
        for (t in listOf("Lenovo Legion Tab Gen 5 12/256GB Wi-Fi", "Ноутбук LENOVO IdeaPad Slim 5 16IPH11", "Lenovo LEGION Y700 Gen5 8,8 TB323FU 12/256", "Lenovo legion y70 2026 5G 12/256"))
            assertEquals(t, 0f, Ranking.relevance("lenovo legion 5", t))
        for (t in listOf("Ноутбук Lenovo Legion 5 15IMH05H", "Lenovo Legion Slim 5 16IRH8", "Lenovo Legion5 Pro"))
            assertTrue(t, Ranking.relevance("lenovo legion 5", t) >= 0.5f)
        assertTrue(Ranking.relevance("playstation 5", "Ігрова приставка Sony PlayStation 5 Slim 1TB") >= 1f)
        assertTrue(Ranking.relevance("iphone 15", "Apple iPhone 15 128GB") >= 1f)
        assertTrue(Ranking.relevance("айфон 15", "Apple iPhone 15 128GB") >= 1f)
        assertTrue(Ranking.relevance("телевизор samsung 55", "Телевізор Samsung Crystal UHD 55 DU7100") >= 0.5f)
        assertTrue(Ranking.relevance("сковорода tefal 28", "Сковорода Tefal Simply Clean 28 см") >= 1f)
        assertTrue(Ranking.relevance("garmin fenix 8", "Garmin Fenix 8 47mm AMOLED") >= 1f)
        assertEquals(0f, Ranking.relevance("garmin fenix 8", "Garmin Fenix E 47mm 8 days battery"))
    }

    @Test
    fun `a variant asked for has to be in the title`() {
        assertEquals(0f, Ranking.relevance("vivo x300 pro", "Смартфон Vivo X300 12/512GB Colorfull (Asian Version)"))
        assertTrue(Ranking.relevance("vivo x300 pro", "VIVO X300Pro, 12/256Гб BLACK") >= 0.5f)
        assertTrue(Ranking.relevance("vivo x300 pro", "Vivo X300 Pro (China) 12/256Gb Mist Blue") >= 1f)
        assertTrue(Ranking.relevance("iphone 17 pro max", "Apple iPhone 17 Pro Max 256Gb") >= 1f)
        assertEquals(0f, Ranking.relevance("iphone 17 pro max", "Apple iPhone 17 Pro 256Gb"))
    }

    @Test
    fun `cheapest among well reviewed sellers`() {
        fun o(i: Int, price: Double, rating: Float?, reviews: Int?) =
            Offer(sourceId = "s$i", sourceName = "s", title = "Sony A6400 Body v$i", price = price, url = "u$i", rating = rating, reviews = reviews)
        val offers = listOf(o(1, 100.0, null, null), o(2, 110.0, 5f, 2), o(3, 120.0, 4.6f, 300), o(4, 115.0, 4.8f, 50), o(5, 105.0, 3.0f, 200))
        val annotated = Ranking.annotate("sony a6400", offers)
        assertEquals(listOf("u4", "u3"), Ranking.top(annotated, Filters(sort = SortMode.PRICE_AND_REVIEWS), TopOptions()).map { it.url })
        assertEquals("u1", Ranking.top(annotated, Filters(sort = SortMode.PRICE), TopOptions()).first().url)
        // Nobody is well reviewed: nothing is hidden.
        assertEquals(2, Ranking.top(Ranking.annotate("sony a6400", offers.take(2)), Filters(sort = SortMode.PRICE_AND_REVIEWS), TopOptions()).size)
        assertEquals(SortMode.PRICE_AND_REVIEWS, SortMode.PRICE.toggleReviews())
        assertEquals(SortMode.SELLER_REVIEWS, SortMode.PRICE_AND_REVIEWS.togglePrice())
        assertEquals(SortMode.PRICE, SortMode.PRICE.togglePrice())
    }
}
