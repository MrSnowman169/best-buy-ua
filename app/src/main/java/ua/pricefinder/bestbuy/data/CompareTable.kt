package ua.pricefinder.bestbuy.data

/**
 * Builds the comparison table straight from specification sheets of one site: no language model
 * is involved, so a value in the table is exactly what the site states.
 */
object CompareTable {
    const val MISSING = "—"
    private const val DEFAULT_IMPORTANT = 12

    private fun key(name: String) = Ranking.normalize(name).filter { it.isLetterOrDigit() }
    private fun comparable(value: String) = value.lowercase().filter { !it.isWhitespace() }

    /**
     * One row per characteristic any product has, in the site's order (a field only later products
     * have is placed after the field that precedes it on their page). A row "differs" when at
     * least two products state different values; a missing value is unknown, not a difference.
     */
    fun build(sheets: List<SpecSheet>): List<CompareRow> {
        val order = ArrayList<String>()
        val names = HashMap<String, String>()
        val values = sheets.map { HashMap<String, String>() }
        sheets.forEachIndexed { i, sheet ->
            var after = -1
            for ((name, value) in sheet.specs) {
                val k = key(name)
                if (k.isEmpty() || value.isBlank()) continue
                var at = order.indexOf(k)
                if (at < 0) {
                    at = after + 1
                    order.add(at, k)
                    names[k] = name
                }
                values[i].putIfAbsent(k, value.trim())
                after = at
            }
        }
        return order.take(SpecSheets.MAX_ROWS).map { k ->
            val row = values.map { it[k] ?: MISSING }
            CompareRow(names.getValue(k), row, differs = row.filter { it != MISSING }.map(::comparable).distinct().size > 1)
        }
    }

    /** The rows to show first when the assistant named none: the first differing ones. */
    fun defaultImportant(rows: List<CompareRow>): List<Int> {
        val differing = rows.indices.filter { rows[it].differs }
        return differing.ifEmpty { rows.indices.toList() }.take(DEFAULT_IMPORTANT)
    }
}
