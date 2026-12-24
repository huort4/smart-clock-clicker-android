package com.huort4.smartclockclicker

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Renders synthetic clock-face sample images (ARGB IntArray) for the unit tests.
 * 2x supersampling gives smooth, anti-aliased edges like a real screenshot.
 * Angle convention: degrees clockwise from 12 o'clock (0 = up, 90 = right).
 */
object TestClockImages {
    const val SIZE = 420
    const val CENTER = 210f
    const val RADIUS = 170f
    const val HAND_HALF_WIDTH = 5f
    const val HAND_LENGTH = 0.78f * RADIUS
    const val HUB_RADIUS = 11f
    private const val SS = 2

    private data class Rgb(val r: Int, val g: Int, val b: Int)

    fun near12Dark() = render(4f, whiteHand = true)
    fun farDark() = render(95f, whiteHand = true)
    fun near12Light() = render(357f, whiteHand = false)
    fun farLight() = render(210f, whiteHand = false)

    fun render(handAngleDeg: Float, whiteHand: Boolean): IntArray {
        val bg: Rgb
        val face: Rgb
        val ring: Rgb
        val tick: Rgb
        val hand: Rgb
        val hub: Rgb
        if (whiteHand) { // dark theme
            bg = Rgb(18, 22, 30)
            face = Rgb(26, 32, 44)
            ring = Rgb(72, 82, 100)
            tick = Rgb(225, 228, 235)
            hand = Rgb(250, 250, 250)
            hub = Rgb(250, 250, 250)
        } else { // light theme
            bg = Rgb(232, 232, 228)
            face = Rgb(244, 244, 240)
            ring = Rgb(120, 120, 120)
            tick = Rgb(35, 35, 35)
            hand = Rgb(15, 15, 15)
            hub = Rgb(15, 15, 15)
        }

        val ang = Math.toRadians(handAngleDeg.toDouble())
        val ux = sin(ang).toFloat()
        val uy = -cos(ang).toFloat()
        val vx = cos(ang).toFloat()
        val vy = sin(ang).toFloat()
        val tipX = ux * HAND_LENGTH
        val tipY = uy * HAND_LENGTH

        val tickX = FloatArray(12)
        val tickY = FloatArray(12)
        for (h in 0 until 12) {
            val ta = Math.toRadians(h * 30.0)
            tickX[h] = sin(ta).toFloat()
            tickY[h] = -cos(ta).toFloat()
        }

        val w = SIZE * SS
        val buf = ByteArray(w * w * 3)
        for (py in 0 until w) {
            val sy = (py + 0.5f) / SS - CENTER
            for (px in 0 until w) {
                val sx = (px + 0.5f) / SS - CENTER
                val dist = hypot(sx, sy)
                var c = bg
                if (dist <= RADIUS) {
                    c = face
                    if (dist >= RADIUS - 3f) c = ring
                    if (dist >= 0.84f * RADIUS && dist <= 0.92f * RADIUS) {
                        for (h in 0 until 12) {
                            val along = sx * tickX[h] + sy * tickY[h]
                            val perp = abs(sx * tickY[h] - sy * tickX[h])
                            if (along > 0f && perp <= 2.6f) {
                                c = tick
                                break
                            }
                        }
                    }
                    val along = sx * ux + sy * uy
                    val perp = abs(sx * vx + sy * vy)
                    if (along in 0f..HAND_LENGTH && perp <= HAND_HALF_WIDTH) {
                        c = hand
                    } else if (along > HAND_LENGTH && hypot(sx - tipX, sy - tipY) <= HAND_HALF_WIDTH + 1f) {
                        c = hand
                    }
                    if (dist <= HUB_RADIUS) c = hub
                }
                val o = (py * w + px) * 3
                buf[o] = c.r.toByte()
                buf[o + 1] = c.g.toByte()
                buf[o + 2] = c.b.toByte()
            }
        }

        // Downsample by averaging SS x SS blocks.
        val out = IntArray(SIZE * SIZE)
        val n = SS * SS
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                var r = 0
                var g = 0
                var b = 0
                for (dy in 0 until SS) {
                    val row = ((y * SS + dy) * w + x * SS) * 3
                    for (dx in 0 until SS) {
                        val o = row + dx * 3
                        r += buf[o].toInt() and 0xFF
                        g += buf[o + 1].toInt() and 0xFF
                        b += buf[o + 2].toInt() and 0xFF
                    }
                }
                out[y * SIZE + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return out
    }
}
