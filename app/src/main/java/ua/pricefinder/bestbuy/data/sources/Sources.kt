package ua.pricefinder.bestbuy.data.sources

/** Every site the app searches, in the order they are shown in the status list. */
object Sources {
    val all: List<Source> = listOf(
        Rozetka, Allo, Prom, Jabko, Hotline, Maudau,
        Comfy, Foxtrot, Citrus, Moyo, Epicentr, Brain, Stylus, Telemart, Kasta, PriceNavigator, Olx,
    )

    const val OLX_ID = "olx"

    fun forMode(used: Boolean, verifiedOnly: Boolean = false, noOlx: Boolean = false): List<Source> =
        all.filter { (if (used) it.handlesUsed else it.handlesNew) && (!verifiedOnly || it.verified) && !(noOlx && it.id == OLX_ID) }
}
