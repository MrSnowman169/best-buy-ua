package ua.pricefinder.bestbuy

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.pricefinder.bestbuy.data.sources.AggregatorOffers
import ua.pricefinder.bestbuy.data.sources.ShopOffer
import ua.pricefinder.bestbuy.data.sources.closingIndex
import ua.pricefinder.bestbuy.data.sources.objectFields
import ua.pricefinder.bestbuy.data.sources.parseHotlineOffers
import ua.pricefinder.bestbuy.data.sources.parsePnOffers
import ua.pricefinder.bestbuy.data.sources.splitTopLevel
import ua.pricefinder.bestbuy.data.sources.stateVariables

/** Hand-written miniatures of the two page formats; shop names and numbers are invented. */
class AggregatorOffersTest {

    // Parameters: a=null b=false c=true d=0 e="новый" f=30500 g=void 0 h="уцененный"
    private val hotlinePage = """
        <html><body><div id="__nuxt"><a href="/go/price/101/">Alpha Shop</a></div>
        <script>window.__NUXT__=(function(a,b,c,d,e,f,g,h){return {layout:"default",state:{product:{title:"Camera X (body)",
        offers:{edges:[
        {node:{_id:"101",condition:e,conditionId:d,conversionUrl:"\u002Fgo\u002Fprice\u002F101\u002F",firmId:1,firmTitle:"Alpha Shop",
          firmExtraInfo:{rating:66,website:"alpha.example"},installment:[],payment:{"card-card":{type:"x",attributes:{fee:[2]},enabled:c}},
          price:f,shipping:"1-2 дні",visible:c},__typename:"OfferEdge"},
        {node:{_id:"102",condition:e,conditionId:d,conversionUrl:"\u002Fgo\u002Fprice\u002F102\u002F",firmTitle:"Beta, the \"best\" {shop}",
          installment:{banks:[{from:"Bank",price:99,min_payment:3030}]},price:27489,shipping:a,visible:c},__typename:"OfferEdge"},
        {node:{_id:"103",condition:h,conditionId:2,conversionUrl:"\u002Fgo\u002Fprice\u002F103\u002F",firmTitle:"Outlet",price:20000,visible:c},__typename:"OfferEdge"},
        {node:{_id:"104",condition:e,conditionId:d,conversionUrl:"\u002Fgo\u002Fprice\u002F104\u002F",firmTitle:"Hidden",price:21000,visible:b},__typename:"OfferEdge"},
        {node:{_id:"105",condition:e,conditionId:d,conversionUrl:"\u002Fgo\u002Fprice\u002F105\u002F",firmTitle:"alpha shop",price:31000,visible:c},__typename:"OfferEdge"},
        {node:{_id:"106",condition:e,conditionId:d,conversionUrl:"\u002Fgo\u002Fprice\u002F106\u002F",firmTitle:a,
          firmExtraInfo:{rating:g,website:"gamma.example"},price:"29000",visible:c},__typename:"OfferEdge"},
        {node:{_id:"107",condition:e,conditionId:d,conversionUrl:"\u002Fgo\u002Fprice\u002F107\u002F",firmTitle:"No price",price:a,visible:c},__typename:"OfferEdge"}
        ],currentSort:"shops",totalCount:7}}}}}(null,false,true,0,"новый",30500,void 0,"уцененный"));</script>
        </body></html>
    """.trimIndent()

    @Test fun hotlineOffersComeFromTheEmbeddedState() {
        val offers = parseHotlineOffers(hotlinePage, "https://hotline.ua/ua/cameras/camera-x-body/")
        assertEquals(
            listOf(
                ShopOffer("Beta, the \"best\" {shop}", 27489.0, "https://hotline.ua/go/price/102/"),
                ShopOffer("gamma.example", 29000.0, "https://hotline.ua/go/price/106/"),
                // The price is a function parameter; the dearer duplicate of the same shop is dropped.
                ShopOffer("Alpha Shop", 30500.0, "https://hotline.ua/go/price/101/"),
            ),
            offers,
        )
    }

    @Test fun hotlineSkipsMarkedDownAndHiddenOffers() {
        val shops = parseHotlineOffers(hotlinePage).map { it.shop }
        assertFalse("Outlet" in shops)
        assertFalse("Hidden" in shops)
        assertFalse("No price" in shops)
    }

    @Test fun hotlinePlainStateWithoutParameters() {
        val page = """<script>window.__NUXT__={"state":{"offers":{"edges":[
            {"node":{"conditionId":0,"conversionUrl":"/go/price/7/","firmTitle":"Solo","price":1500.5,"visible":true}}]}}};</script>"""
        assertEquals(listOf(ShopOffer("Solo", 1500.5, "https://hotline.ua/go/price/7/")), parseHotlineOffers(page))
    }

    @Test fun hotlinePageWithoutStateGivesNothing() {
        assertTrue(parseHotlineOffers("<html><body><a href=\"/go/price/1/\">Shop</a></body></html>").isEmpty())
        assertTrue(parseHotlineOffers("<script>window.__NUXT__=(function(a){return {offers:{edges:[{node:{price:a").isEmpty())
    }

    @Test fun stateHelpers() {
        val js = """x=(function(a,b,c){return {k:[a,"}("]}}(1,"p,q)",{z:[1,2]}));"""
        assertEquals(mapOf("a" to "1", "b" to "\"p,q)\"", "c" to "{z:[1,2]}"), stateVariables(js, 0))
        assertEquals(listOf("1", "\"a,b\"", "[2,3]", "{c:4,d:5}", "void 0"), splitTopLevel("""1, "a,b",[2,3],{c:4,d:5},void 0"""))
        assertEquals(7, closingIndex("""{a:"}"}tail""", 0))
        assertEquals(-1, closingIndex("{a:[1,2]", 0))
        assertEquals(
            mapOf("a" to "1", "b:c" to "{d:2,e:\"x:y\"}", "f" to "g"),
            objectFields("""{a:1,"b:c":{d:2,e:"x:y"},f:g}"""),
        )
        assertTrue(objectFields("[1,2]").isEmpty())
    }

    private val pnPage = """
        <div class="product__priceWrapper sort-price">
          <div class="product__priceRow2"><div class="product__priceRow2-row">
            <div class="product__priceRow2-head">
              <div class="product__priceRow2-price">
                <a class="price-link" data-price="28299" href="/click/price/11/?token=aa&amp;ip=1" rel="nofollow">
                  <strong class="price-with-delivery">28 523</strong> <strong class="price-base">28 299</strong> <span>грн</span></a>
              </div>
              <div class="product__priceRow2-title"><a href="/click/price/11/?token=aa&amp;ip=1"><img alt="Alpha Shop" src="a.png"></a></div>
            </div>
            <div class="product__priceRow2-content">
              <div class="product__priceRow2-availability">
                <span>Гарантія <strong>12 міс</strong></span><span>Наявність <strong>є на складі</strong></span>
              </div>
              <a class="btn" href="/click/price/11/?token=aa&amp;ip=1"><span>В магазин</span></a>
            </div>
          </div></div>
          <div class="product__priceRow2"><div class="product__priceRow2-row">
            <div class="product__priceRow2-price">
              <a class="price-link" href="/click/price/12/?token=bb&amp;ip=2"><strong>27 100</strong> <span>грн</span></a>
            </div>
            <div class="product__priceRow2-title"><a href="/click/price/12/?token=bb&amp;ip=2">Beta Store</a></div>
            <div class="product__priceRow2-availability"><span>Наявність <strong>під замовлення</strong></span></div>
          </div></div>
          <div class="product__priceRow2"><div class="product__priceRow2-row">
            <div class="product__priceRow2-price"><a class="price-link" data-price="0" href="/click/price/13/">ціну уточнюйте</a></div>
            <div class="product__priceRow2-title"><a href="/click/price/13/"><img alt="No Price" src="c.png"></a></div>
          </div></div>
          <div class="product__priceRow2"><div class="product__priceRow2-row">
            <div class="product__priceRow2-price"><a class="price-link" data-price="29900" href="/click/price/14/?ip=4">29 900 грн</a></div>
            <div class="product__priceRow2-title"><a href="/click/price/14/?ip=4"><img alt="ALPHA SHOP" src="a.png"></a></div>
          </div></div>
        </div>
        <a class="show-more" href="/md/1/?full-price=1">Показати ще...</a>
    """.trimIndent()

    @Test fun pnRows() {
        val offers = parsePnOffers(Jsoup.parse(pnPage, "https://pn.com.ua/md/1/"))
        assertEquals(
            listOf(
                ShopOffer("Beta Store", 27100.0, "https://pn.com.ua/click/price/12/?token=bb&ip=2", inStock = false),
                // The shop's own price, not the one with delivery added.
                ShopOffer("Alpha Shop", 28299.0, "https://pn.com.ua/click/price/11/?token=aa&ip=1", inStock = true),
            ),
            offers,
        )
    }

    @Test fun pnPageWithoutRowsGivesNothing() {
        assertTrue(parsePnOffers(Jsoup.parse("<html><body><p>Нічого не знайдено</p></body></html>", "https://pn.com.ua/")).isEmpty())
    }

    @Test fun supportedSources() {
        assertTrue(AggregatorOffers.supports("hotline"))
        assertTrue(AggregatorOffers.supports("pn"))
        assertFalse(AggregatorOffers.supports("rozetka"))
        assertFalse(AggregatorOffers.supports(""))
    }
}
