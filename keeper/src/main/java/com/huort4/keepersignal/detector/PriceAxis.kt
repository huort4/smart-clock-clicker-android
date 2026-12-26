package com.huort4.keepersignal.detector

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

data class PriceLabel(val text: String, val centerY: Int)

data class AxisPoint(val price: Double, val y: Double)

/** Maps a screen y to a price using the price labels on the right side of the chart. */
class PriceAxis private constructor(private val points: List<AxisPoint>) {
    val known: Boolean get() = points.size >= 2

    fun priceAt(y: Double): Double {
        if (points.size == 1) return points[0].price
        var n = 0.0
        var sx = 0.0
        var sy = 0.0
        var sxx = 0.0
        var sxy = 0.0
        for (p in points) {
            n += 1.0
            sx += p.y
            sy += p.price
            sxx += p.y * p.y
            sxy += p.y * p.price
        }
        val den = n * sxx - sx * sx
        if (abs(den) < 1e-9) return points[0].price
        val slope = (n * sxy - sx * sy) / den
        val intercept = (sy - slope * sx) / n
        return intercept + slope * y
    }

    companion object {
        fun fit(labels: List<PriceLabel>): PriceAxis? {
            val points = labels.mapNotNull { label ->
                PriceText.parse(label.text)?.let { AxisPoint(it, label.centerY.toDouble()) }
            }.distinctBy { it.y.roundToInt() }
            if (points.size < 2) return null
            val spread = points.maxOf { it.y } - points.minOf { it.y }
            if (spread < 30) return null
            val prices = points.map { it.price }
            if (prices.distinct().size < 2) return null
            // Reject labels that do not fit a line (for example mixed volume and price labels).
            val axis = PriceAxis(points)
            val priceRange = prices.max() - prices.min()
            if (priceRange <= 0) return null
            for (p in points) {
                val predicted = axis.priceAt(p.y)
                if (abs(predicted - p.price) > priceRange * 0.25 + 1e-9) return null
            }
            return axis
        }
    }
}

/** Reads price labels such as "$807.50", "0.00001234", "1,234.5" or "12.3K". */
object PriceText {
    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val pi = persianDigits.indexOf(ch)
            val ai = arabicDigits.indexOf(ch)
            when {
                pi >= 0 -> sb.append(('0' + pi))
                ai >= 0 -> sb.append(('0' + ai))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun parse(input: String): Double? {
        var s = normalizeDigits(input).trim()
        if (s.isEmpty()) return null
        if (s.contains('%') || s.contains(':') || s.contains('/')) return null
        s = s.replace("$", "").replace("،", "").replace(",", "").replace(" ", "")
        if (s.isEmpty()) return null
        var multiplier = 1.0
        val last = s.last().uppercaseChar()
        if (last == 'K' || last == 'M' || last == 'B' || last == 'T') {
            multiplier = when (last) {
                'K' -> 1e3
                'M' -> 1e6
                'B' -> 1e9
                else -> 1e12
            }
            s = s.dropLast(1)
        }
        if (s.isEmpty() || s == "." || s == "-") return null
        if (!s.matches(Regex("-?\\d+(\\.\\d+)?"))) return null
        val value = s.toDoubleOrNull() ?: return null
        return value * multiplier
    }
}

/** Formats prices from 0.00001 up to 800 with enough decimals. */
object PriceFormat {
    fun format(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "-"
        val absValue = abs(value)
        return when {
            absValue >= 1000 -> "%,.2f".format(value)
            absValue >= 100 -> "%.2f".format(value)
            absValue >= 1 -> "%.3f".format(value)
            absValue >= 0.01 -> "%.4f".format(value)
            absValue >= 0.0001 -> "%.6f".format(value)
            absValue >= 1e-8 -> "%.8f".format(value)
            else -> "%.2e".format(value)
        }.trimEnd('0').trimEnd('.')
    }

    fun percent(value: Double, digits: Int = 2): String =
        "%.${digits}f".format(value * 100.0)

    fun pow10(exponent: Int): Double = 10.0.pow(exponent)
}
