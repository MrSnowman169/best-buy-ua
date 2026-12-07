package ua.pricefinder.bestbuy

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import ua.pricefinder.bestbuy.data.CompareTable
import ua.pricefinder.bestbuy.data.SpecSheet
import ua.pricefinder.bestbuy.data.SpecSheets
import ua.pricefinder.bestbuy.data.net.Http

class SpecSheetsTest {
    private fun hits(vararg titles: String) = titles.mapIndexed { i, t -> SpecSheets.Hit(t, "https://pn.com.ua/md/$i/") }
    private fun picked(title: String, vararg candidates: String) = SpecSheets.pick(title, hits(*candidates))?.title

    // ---------- search query ----------

    @Test fun queryKeepsBrandAndModelOnly() {
        assertEquals("vivo x300 pro", SpecSheets.searchQueries("Смартфон vivo X300 Pro 16/512GB Phantom Black (Global)").first())
        assertEquals("vivo x300", SpecSheets.searchQueries("Мобільний телефон Vivo X300 12/256 ГБ Halo Pink").first())
        assertEquals("sony alpha 6700", SpecSheets.searchQueries("Фотоапарат Sony Alpha 6700 Body Black").first())
        assertEquals("sony fx30", SpecSheets.searchQueries("Відеокамера Sony FX30 body (ILME-FX30B)").first())
    }

    @Test fun queryDropsArticleNumberAndUnits() {
        assertEquals("tefal simply clean 28", SpecSheets.searchQueries("Сковорода Tefal Simply Clean 28 см (B5570623)").first())
    }

    @Test fun queryHasShorterRetry() {
        val q = SpecSheets.searchQueries("Apple iPhone 15 Pro Max 256GB Natural Titanium")
        assertEquals("apple iphone 15 pro max", q.first()); assertTrue("apple iphone 15" in q)
    }

    @Test fun cyrillicOnlyTitleStillGivesQuery() {
        assertEquals("сковорода биол 24", SpecSheets.searchQueries("Сковорода Біол 24 см").first())
    }

    @Test fun plusGluedToModelIsAVariant() {
        assertTrue("plus" in SpecSheets.modelTokens("Samsung Galaxy S24+ 12/256GB"))
        assertFalse("plus" in SpecSheets.modelTokens("Sony FX30 + XLR-H1 Kit"))
    }

    // ---------- choosing the search hit ----------

    private val vivo = arrayOf(
        "Vivo X300 FE 12/512Gb Graphite Black", "Vivo X300 Ultra 16/512Gb Black", "Vivo X300 16/512Gb Phantom Black",
        "Vivo X300s 12/256Gb Black", "Vivo X300 Pro (Europe) 16/1Tb Phantom Black", "Vivo X300 16/256Gb Summit Red",
    )

    @Test fun baseModelIsNotTheProOrOtherVariants() {
        assertEquals("Vivo X300 16/512Gb Phantom Black", picked("Смартфон vivo X300 16/512GB Phantom Black", *vivo))
        assertEquals("Vivo X300 16/256Gb Summit Red", picked("vivo X300 16/256GB Red", *vivo))
    }

    @Test fun proIsNotTheBaseModel() {
        assertEquals("Vivo X300 Pro (Europe) 16/1Tb Phantom Black", picked("Смартфон vivo X300 Pro 16/512GB Dune Brown", *vivo))
        assertNull(picked("vivo X300 Pro 12/256", "Vivo X300 16/512Gb Phantom Black", "Vivo X300 Ultra 16/512Gb Black"))
        assertNull(picked("vivo X300 12/256", "Vivo X300 Pro (Global) 12/256Gb Mist Blue", "Vivo X300s 12/256Gb Black"))
    }

    @Test fun bodyIsNotAKit() {
        assertEquals("Sony FX30 Body", picked("Відеокамера Sony FX30 body", "Sony FX30 + XLR-H1 Kit", "Sony FX30 Body"))
        assertEquals("Sony Alpha A6700 Kit 18-135", picked("Sony Alpha A6700 kit 18-135mm", "Sony Alpha A6700 Body", "Sony Alpha A6700 Kit 16-50", "Sony Alpha A6700 Kit 18-135"))
    }

    @Test fun numberAloneMatchesLetterAbbreviation() {
        assertEquals("Sony Alpha A6700 Body", picked("Фотоапарат Sony Alpha 6700 Body", "Sony Alpha A6700 Body", "Sony Alpha A6700 Kit 16-50", "Sony Alpha A6400 Body"))
        assertNull(picked("Sony Alpha 6700", "Sony Alpha A6400 Body", "Sony Alpha A7 IV Body"))
    }

    @Test fun articleNumberBreaksTie() {
        val pans = arrayOf("Tefal Simply Clean 28 см (B5570623)", "Tefal Simply Clean 28 см (B5671953)", "Tefal Simply Clean 24 см (B5570423)")
        assertEquals(pans[1], picked("Сковорода Tefal Simply Clean 28 см B5671953", *pans))
        assertEquals(pans[0], picked("Сковорода Tefal Simply Clean 28 см", *pans))
        assertNull(picked("Сковорода Tefal Simply Clean 26 см", *pans))
    }

    @Test fun otherSeriesOfTheBrandIsRejected() {
        assertNull(picked("Сковорода TEFAL Unlimited 28 см G2550672", "Tefal Halo 28 см C3120653", "Tefal Simply Clean 28 см (B5570623)"))
        assertEquals("Tefal Unlimited 28 см (G2550672)", picked("Сковорода TEFAL Unlimited 28 см G2550672", "Tefal Halo 28 см C3120653", "Tefal Unlimited 28 см (G2550672)"))
    }

    @Test fun seriesWordMayBeLeftOutNextToAModelCode() {
        assertEquals("Sony Alpha A6700 Body", picked("Фотоапарат Sony A6700 body", "Sony Alpha A6700 Body", "Sony Alpha A6400 Body"))
        assertEquals("Samsung Galaxy S24 8/256Gb", picked("Смартфон Samsung S24 8/256GB Onyx Black", "Samsung Galaxy S24 FE 8/256Gb", "Samsung Galaxy S24 8/256Gb"))
    }

    @Test fun otherBrandOrProductIsRejected() {
        assertNull(picked("Samsung Galaxy S24 8/256GB", "Samsung Galaxy S24 FE 8/256Gb", "Samsung Galaxy S24 Ultra 12/256Gb", "Samsung Odyssey G5 S24DG300"))
        assertNull(picked("Xiaomi 14 12/256", "Vivo X300 16/512Gb"))
    }

    // ---------- pages ----------

    private val pnSearch = """
        <ul class="catalog__list"><li class="catalog__block"><div class="catalog__block-wrapper">
          <a class="pay-parts" href="/md/5426873/?part_pay=1#prices"></a>
          <a href="/md/5426873/" class="catalog__block-head">Sony FX30 Body</a>
          <a class="catalog__block-img" href="/md/5426873/"><img src="x.jpg"></a>
        </div></li>
        <li class="catalog__block"><a href="/md/5917947/" class="catalog__block-head">Sony FX30 + XLR-H1 Kit</a></li></ul>
        <a class="product__products-block" href="/md/77/"><span class="span">Sony FX3 Body</span><b>100 ... 200 грн</b></a>
    """

    @Test fun pnSearchHits() {
        val found = SpecSheets.parsePnSearch(Jsoup.parse(pnSearch, "https://pn.com.ua/search/?fn=sony+fx30"))
        assertEquals(listOf("Sony FX30 Body", "Sony FX30 + XLR-H1 Kit", "Sony FX3 Body"), found.map { it.title })
        assertEquals("https://pn.com.ua/md/5426873/", found[0].url)
    }

    private val pnProduct = """
        <h1><span>Смартфон Vivo X300 Pro (Global) 12/256Gb Mist Blue</span></h1>
        <div class="product__description"><div class="product__th"><div class="product__th-title">Загальні характеристики</div>
        <div class="product__th-table"><table>
          <tr><td>Виробник</td><td><a href="/vendor/vivo/">VIVO</a></td></tr>
          <tr><td>Вид<span class="filter-description" data-param_id="54457"><svg viewBox="0 0 18 18"><use xlink:href="#svgHelp"></use></svg></span></td><td>Смартфон, 2025 рік</td></tr>
          <tr><td>Порожнє</td><td></td></tr>
        </table></div>
        <div class="product__th-title">Основна камера</div><div class="product__th-table"><table>
          <tr><td>Основний об'єктив</td><td>50 Мп, f/1.57</td></tr><tr><td>Перископний</td><td>200 Мп, f/2.67</td></tr>
        </table></div>
        <div class="product__th-title">Фронтальна камера</div><div class="product__th-table"><table>
          <tr><td>Основний об'єктив</td><td>50 Мп, f/2.0</td></tr>
        </table></div></div>
        <div class="product__th product__th-link"><a href="/x/">Усі характеристики</a></div></div>
        <table><tr><td>Доставка</td><td>Нова Пошта</td></tr></table>
    """

    @Test fun pnSpecTableKeepsOrderAndQualifiesRepeatedNames() {
        val specs = SpecSheets.parsePnSpecs(Jsoup.parse(pnProduct, "https://pn.com.ua/md/1/"))
        assertEquals(
            listOf(
                "Виробник" to "VIVO", "Вид" to "Смартфон, 2025 рік",
                "Основний об'єктив" to "50 Мп, f/1.57", "Перископний" to "200 Мп, f/2.67",
                "Фронтальна камера: Основний об'єктив" to "50 Мп, f/2.0",
            ),
            specs,
        )
    }

    private val hotlineProduct = """
        <div class="specifications"><div class="specifications__content"><span class="specifications-list">
          <span class="specifications-list__item specifications-list__item--bullet"><!----> Смартфон<!----></span>
          <span class="specifications-list__item"><span class="text-gray">Екран:</span> 6,31&quot;;</span>
          <span class="specifications-list__item"><!----> LTPO AMOLED;</span>
          <span class="specifications-list__item specifications-list__item--bullet"><!----> 120 Гц<!----></span>
          <span class="specifications-list__item specifications-list__item--bullet"><span class="text-gray">Акумулятор:</span> 5360 мА·год<!----></span>
          <span class="specifications-list__item specifications-list__item--bullet"><!----> IP68<!----></span>
          <span class="specifications-list__item specifications-list__item--bullet"><span class="text-gray">NFC:</span> +<!----></span> ...
        </span></div></div>
    """

    @Test fun hotlineSummaryList() {
        val specs = SpecSheets.parseHotlineSpecs(Jsoup.parse(hotlineProduct, "https://hotline.ua/ua/x/y/"))
        assertEquals(
            listOf("Тип" to "Смартфон", "Екран" to "6,31\", LTPO AMOLED, 120 Гц", "Акумулятор" to "5360 мА·год", "Особливості" to "IP68", "NFC" to "+"),
            specs,
        )
    }

    @Test fun hotlineSearchHits() {
        val html = """<div class="list-item"><a class="item-title" href="/ua/mobile/vivo-x300-16256gb-red/"> vivo X300 16/256GB Red </a></div>"""
        val found = SpecSheets.parseHotlineSearch(Jsoup.parse(html, "https://hotline.ua/ua/sr/?q=x"))
        assertEquals("vivo X300 16/256GB Red", found.single().title)
        assertEquals("https://hotline.ua/ua/mobile/vivo-x300-16256gb-red/", found.single().url)
    }

    // ---------- table ----------

    private fun sheet(vararg specs: Pair<String, String>) = SpecSheet("Прайс Навігатор", "x", "u", specs.toList())

    @Test fun tableMatchesFieldsKeepsSiteOrderAndMarksDifferences() {
        val rows = CompareTable.build(
            listOf(
                sheet("Екран" to "6.31\", 120 Гц", "Основний об'єктив" to "200 Мп", "Акумулятор" to "5360 мАг", "NFC" to "є"),
                sheet("Екран" to "6.78\", 120 Гц", "Основний об'єктив" to "50 Мп", "Перископний" to "200 Мп", "Акумулятор" to "6510 мАг", "nfc" to "Є"),
            ),
        )
        assertEquals(listOf("Екран", "Основний об'єктив", "Перископний", "Акумулятор", "NFC"), rows.map { it.name })
        assertEquals(listOf("—", "200 Мп"), rows[2].values)
        assertEquals(listOf(true, true, false, true, false), rows.map { it.differs })
        assertEquals(listOf(0, 1, 3), CompareTable.defaultImportant(rows))
    }

    @Test fun tableOfThreeProducts() {
        val rows = CompareTable.build(listOf(sheet("A" to "1"), sheet("B" to "2", "A" to "1"), sheet("A" to "3", "C" to "x")))
        assertEquals(listOf("B", "A", "C"), rows.map { it.name })
        assertEquals(listOf("1", "1", "3"), rows[1].values)
        assertTrue(rows[1].differs)
        assertFalse(rows[0].differs)
    }

    @Test fun memoryComesFromTheOffersTitle() {
        val specs = listOf("Оперативна пам'ять" to "16 Гб (LPDDR5X)", "Вбудована пам'ять" to "1 Тб (UFS 4.1)", "Екран" to "6.78\"")
        val fixed = SpecSheets.withTitleMemory("Смартфон vivo X300 Pro 12/256GB", "Vivo X300 Pro (Europe) 16/1Tb Phantom Black", specs)
        assertEquals(listOf("12 Гб (LPDDR5X)", "256 Гб (UFS 4.1)", "6.78\""), fixed.map { it.second })
        assertEquals(specs, SpecSheets.withTitleMemory("vivo X300 Pro 16/1TB", "Vivo X300 Pro 16/1Tb", specs))
        assertEquals(specs, SpecSheets.withTitleMemory("vivo X300 Pro", "Vivo X300 Pro 16/1Tb", specs))
    }

    @Test fun salesTalkAfterTheNameIsIgnored() {
        assertEquals("Vivo X300 Pro", SpecSheets.nameOf("Vivo X300 Pro — флагман 2025, 16/512 ГБ, 12/256 200 Мп, Гарантія"))
        assertEquals("Vivo X300", SpecSheets.nameOf("Vivo X300, 12/256, black"))
        assertEquals("Навушники Sony WH-1000XM5 Black", SpecSheets.nameOf("Навушники Sony WH-1000XM5 Black"))
        assertEquals("vivo x300 pro", SpecSheets.searchQueries("Vivo X300 Pro — флагман 2025, 16/512 ГБ, 12/256 200 Мп, Гарантія").first())
        val hits = listOf(SpecSheets.Hit("Vivo X300 16/512Gb Phantom Black", "u1"), SpecSheets.Hit("Vivo X300 Pro (China) 12/256Gb Mist Blue", "u2"))
        assertEquals("u2", SpecSheets.pick("Vivo X300 Pro — флагман 2025, 16/512 ГБ, 12/256 200 Мп, Гарантія", hits)?.url)
        assertEquals("u1", SpecSheets.pick("Vivo X300, 12/256, black", hits)?.url)
    }

    // ---------- the real sites: run with SPEC_LIVE=1, a handful of page requests ----------

    @Test fun liveSheets() {
        assumeTrue(System.getenv("SPEC_LIVE") == "1")
        val titles = (System.getenv("SPEC_TITLES") ?: "Смартфон vivo X300 16/512GB Phantom Black|Смартфон vivo X300 Pro 12/256GB Mist Blue").split('|')
        SpecSheets.trace = { println("LIVE trace $it") }
        val sheets = runBlocking { SpecSheets.fetchAll(titles, Http()) }
        sheets.forEachIndexed { i, s -> println("LIVE ${titles[i]} -> ${s?.source} | ${s?.productName} | ${s?.specs?.size} rows | ${s?.url}") }
        if (sheets.all { it != null }) {
            val rows = CompareTable.build(sheets.filterNotNull())
            println("LIVE table ${rows.size} rows, ${rows.count { it.differs }} differ")
            rows.forEach { println("LIVE   ${if (it.differs) "≠" else " "} ${it.name} | ${it.values.joinToString(" | ") { v -> v.take(60) }}") }
        }
        assertNotNull(sheets.firstOrNull())
    }
}
