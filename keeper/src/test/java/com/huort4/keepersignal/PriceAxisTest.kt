package com.huort4.keepersignal

import com.huort4.keepersignal.detector.KeeperText
import com.huort4.keepersignal.detector.PriceAxis
import com.huort4.keepersignal.detector.PriceFormat
import com.huort4.keepersignal.detector.PriceLabel
import com.huort4.keepersignal.detector.PriceText
import com.huort4.keepersignal.detector.ScreenTextItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceAxisTest {

    @Test
    fun parsesPricesFromVerySmallToHuge() {
        assertEquals(807.50, PriceText.parse("$807.50")!!, 1e-9)
        assertEquals(0.00001234, PriceText.parse("0.00001234")!!, 1e-15)
        assertEquals(1234.5, PriceText.parse("1,234.5")!!, 1e-9)
        assertEquals(12_300.0, PriceText.parse("12.3K")!!, 1e-9)
        assertEquals(807.5, PriceText.parse("۸۰۷.۵")!!, 1e-9)
        assertNull(PriceText.parse("1:30"))
        assertNull(PriceText.parse("+0.5%"))
        assertNull(PriceText.parse("abc"))
    }

    @Test
    fun axisMapsYToPrice() {
        val axis = PriceAxis.fit(
            listOf(
                PriceLabel("$810.00", 500),
                PriceLabel("$805.00", 1000),
                PriceLabel("$800.00", 1500)
            )
        )
        assertNotNull(axis)
        assertEquals(805.0, axis!!.priceAt(1000.0), 0.01)
        assertEquals(810.0, axis.priceAt(500.0), 0.01)
        assertEquals(800.0, axis.priceAt(1500.0), 0.01)
    }

    @Test
    fun axisNeedsTwoConsistentLabels() {
        assertNull(PriceAxis.fit(listOf(PriceLabel("$800.00", 500))))
        assertNull(
            PriceAxis.fit(
                listOf(
                    PriceLabel("$800.00", 500),
                    PriceLabel("$1.2M", 501)
                )
            )
        )
    }

    @Test
    fun formatsSmallAndLargePrices() {
        assertEquals("807.5", PriceFormat.format(807.5))
        assertEquals("0.000012", PriceFormat.format(0.000012))
        assertEquals("0.5", PriceFormat.format(0.5))
    }

    @Test
    fun readsKeeperHeaderAndAxisLabels() {
        val width = 1080
        val height = 2400
        val texts = listOf(
            ScreenTextItem("Zcash", 50, 100, 250, 150),
            ScreenTextItem("$807.50", 800, 180, 1030, 250),
            ScreenTextItem("قرارداد دائمی", 50, 160, 300, 200),
            ScreenTextItem("$810.00", 950, 490, 1040, 510),
            ScreenTextItem("$805.00", 950, 990, 1040, 1010),
            ScreenTextItem("$800.00", 950, 1490, 1040, 1510)
        )
        assertTrue(KeeperText.isKeeperScreen("com.ton_keeper", texts))
        assertEquals(807.50, KeeperText.currentPrice(texts, width, height)!!, 1e-9)
        val labels = KeeperText.axisLabels(texts, width, height)
        assertEquals(3, labels.size)
        val axis = PriceAxis.fit(labels)
        assertNotNull(axis)
        assertEquals(805.0, axis!!.priceAt(1000.0), 1.0)
    }

    @Test
    fun ownAppIsNotKeeper() {
        val texts = listOf(ScreenTextItem("Keeper Signal", 10, 10, 200, 40))
        assertTrue(!KeeperText.isKeeperScreen("com.huort4.keepersignal", texts, "com.huort4.keepersignal"))
    }
}
