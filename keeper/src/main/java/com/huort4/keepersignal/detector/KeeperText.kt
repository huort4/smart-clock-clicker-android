package com.huort4.keepersignal.detector

/** Text found on screen through the accessibility service. */
data class ScreenTextItem(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerY: Int get() = (top + bottom) / 2
    val height: Int get() = bottom - top
    val width: Int get() = right - left
}

/** Keeper screen facts read from accessibility text: open screen, big price, axis labels. */
object KeeperText {
    private val keeperPackageHints = listOf("ton_keeper", "tonkeeper", "keeper")

    fun isKeeperScreen(packageName: String?, texts: List<ScreenTextItem>, ownPackage: String? = null): Boolean {
        if (packageName != null && ownPackage != null && packageName == ownPackage) return false
        if (packageName != null) {
            val lower = packageName.lowercase()
            if (keeperPackageHints.any { lower.contains(it) }) return true
        }
        return texts.any {
            val t = it.text
            t.contains("قرارداد دائمی") ||
                t.contains("Perpetual", ignoreCase = true) ||
                t.contains("Lighter", ignoreCase = true)
        }
    }

    /** Biggest price-like text in the top half of the screen, for example "$807.50". */
    fun currentPrice(texts: List<ScreenTextItem>, screenWidth: Int, screenHeight: Int): Double? {
        val candidates = texts.mapNotNull { item ->
            if (item.width <= 0 || item.height <= 0) return@mapNotNull null
            if (item.centerY > screenHeight * 0.45) return@mapNotNull null
            if (item.left < screenWidth * 0.25) return@mapNotNull null
            val value = PriceText.parse(item.text) ?: return@mapNotNull null
            if (value <= 0.0) return@mapNotNull null
            Triple(item, value, item.width.toLong() * item.height)
        }
        return candidates.maxByOrNull { it.third }?.second
    }

    /** Price labels on the right edge of the screen, used to map candle pixels to prices. */
    fun axisLabels(texts: List<ScreenTextItem>, screenWidth: Int, screenHeight: Int): List<PriceLabel> {
        val out = ArrayList<PriceLabel>()
        for (item in texts) {
            if (item.left < screenWidth * 0.55) continue
            if (item.centerY < screenHeight * 0.2) continue
            if (item.width <= 0 || item.height <= 0 || item.height > 60) continue
            val value = PriceText.parse(item.text) ?: continue
            if (value <= 0.0) continue
            out.add(PriceLabel(item.text, item.centerY))
        }
        return out
    }
}
