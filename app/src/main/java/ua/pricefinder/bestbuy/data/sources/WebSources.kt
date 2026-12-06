package ua.pricefinder.bestbuy.data.sources

import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.SourceKind

/**
 * Shops that render search results with JavaScript. The page is opened in an
 * off-screen WebView and [tiles] (a JS expression) collects the product tiles.
 *
 * The expression must evaluate to an array of objects with short keys:
 *   t title, u url, p price text, o old price text, i image url,
 *   s in stock (bool), r rating (number), n reviews count, c offers count,
 *   f price is a "from" price (bool), d used (bool), m seller name
 */
abstract class WebSource(
    final override val id: String,
    final override val name: String,
    final override val kind: SourceKind = SourceKind.SHOP,
) : Source {
    abstract fun url(query: String, used: Boolean): String
    abstract val tiles: String

    override suspend fun search(query: String, used: Boolean, env: SourceEnv, refurbished: Boolean): List<Offer> {
        val raw = env.web.load(url(query, used), wrap(tiles))
        return lenientJson.parseToJsonElement(raw).arr.mapNotNull { e ->
            val title = e["t"].str?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val link = e["u"].str?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val price = parsePrice(e["p"].str) ?: return@mapNotNull null
            offer(
                this, title, link, price,
                oldPrice = parsePrice(e["o"].str),
                priceIsFrom = e["f"].bool ?: false,
                image = e["i"].str,
                inStock = e["s"].bool ?: true,
                used = e["d"].bool ?: used,
                seller = e["m"].str,
                rating = e["r"].dbl?.toFloat(),
                reviews = e["n"].dbl?.toInt(),
                offersCount = e["c"].dbl?.toInt(),
            )
        }
    }

    private fun wrap(expr: String) = """
        (function(){
          try {
            // Scroll a screen further on every poll so lazily rendered tiles appear.
            try{window.scrollBy(0,2500)}catch(x){}
            var T=function(e){return e?(e.innerText||e.textContent||'').replace(/\s+/g,' ').trim():''};
            var A=function(e,a){return e?(e.getAttribute(a)||''):''};
            var H=function(e){return e&&e.href?e.href:''};
            var I=function(e){if(!e)return '';var s=e.currentSrc||e.src||A(e,'data-src')||A(e,'data-lazy')||'';
              if(!s||s.indexOf('data:')===0){var ss=A(e,'srcset')||A(e,'data-srcset');if(ss)s=ss.split(',')[0].trim().split(' ')[0];}
              try{return s?new URL(s,location.href).href:''}catch(x){return ''}};
            var Q=function(r,s){return r?r.querySelector(s):null};
            var QA=function(r,s){return Array.prototype.slice.call((r||document).querySelectorAll(s))};
            var N=function(s){var m=(s||'').replace(/\s/g,'').match(/\d+([.,]\d+)?/);return m?parseFloat(m[0].replace(',','.')):null};
            var out=($expr);
            return JSON.stringify((out||[]).filter(function(x){return x&&x.t&&x.u&&x.p}));
          } catch(e) { return '[]'; }
        })()
    """.trimIndent()
}

object Rozetka : WebSource("rozetka", "Rozetka", SourceKind.MARKETPLACE) {
    override val verified = true
    override val handlesUsed = true
    override fun url(query: String, used: Boolean) = "https://rozetka.com.ua/ua/search/?text=${enc(query)}"
    override val tiles = """
        QA(document,'rz-product-tile').map(function(c){
          var a=Q(c,'a.tile-title');
          return {t:T(a),u:H(a),p:T(Q(c,'div.price')),o:T(Q(c,'div.old-price')),i:I(Q(c,'a.tile-image-host img')),
            n:N(T(Q(c,'span.d-flex.items-center'))),
            s:!/Немає в наявності|Закінчився|Нет в наличии|Закончился/i.test(T(c))};
        })
    """
}

object Comfy : WebSource("comfy", "Comfy") {
    override val verified = true
    override fun url(query: String, used: Boolean) = "https://comfy.ua/ua/search/?q=${enc(query)}"
    override val tiles = """
        QA(document,'.product-tile-catalog').map(function(c){
          var a=Q(c,'a.product-tile-title__name');
          return {t:T(a),u:H(a),p:T(Q(c,'.product-tile-price__current')),o:T(Q(c,'.product-tile-price__old-value')),
            i:I(Q(c,'img')),r:N(T(Q(c,'.rating-number-box__value'))),n:N(T(Q(c,'.product-tile-feedback__reviews'))),
            s:!/Немає в наявності|Нет в наличии|Повідомити про наявність|Товар закінчився/i.test(T(c))};
        })
    """
}
