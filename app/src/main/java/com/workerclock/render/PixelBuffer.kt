package com.workerclock.render

/**
 * Pure-Kotlin integer pixel framebuffer (320x180 ARGB_8888).
 *
 * Guarantees crisp pixel art: every drawing primitive operates exclusively on integer
 * coordinates with zero anti-aliasing, zero sub-pixel blending, and bounds-checked clipping.
 */
class PixelBuffer(
    val width: Int,
    val height: Int
) {
    val pixels: IntArray = IntArray(width * height)

    fun clear(argb: Int) {
        pixels.fill(argb)
    }

    fun setPixel(x: Int, y: Int, argb: Int) {
        if (x < 0 || x >= width || y < 0 || y >= height) return
        if ((argb ushr 24) == 0) return
        pixels[y * width + x] = argb
    }

    fun getPixel(x: Int, y: Int): Int {
        if (x < 0 || x >= width || y < 0 || y >= height) return 0
        return pixels[y * width + x]
    }

    fun fillRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        if (w <= 0 || h <= 0 || (argb ushr 24) == 0) return
        val x0 = x.coerceAtLeast(0)
        val y0 = y.coerceAtLeast(0)
        val x1 = (x + w).coerceAtMost(width)
        val y1 = (y + h).coerceAtMost(height)
        if (x0 >= x1 || y0 >= y1) return

        for (row in y0 until y1) {
            val rowOffset = row * width
            for (col in x0 until x1) {
                pixels[rowOffset + col] = argb
            }
        }
    }

    fun strokeRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        if (w <= 0 || h <= 0) return
        fillRect(x, y, w, 1, argb)
        fillRect(x, y + h - 1, w, 1, argb)
        fillRect(x, y, 1, h, argb)
        fillRect(x + w - 1, y, 1, h, argb)
    }

    fun drawSprite(
        sprite: PixelSprite,
        x: Int,
        y: Int,
        palette: Palette,
        flipX: Boolean = false
    ) {
        val sw = sprite.width
        val sh = sprite.height
        for (sy in 0 until sh) {
            val py = y + sy
            if (py < 0 || py >= height) continue
            val rowOff = py * width
            for (sx in 0 until sw) {
                val srcX = if (flipX) (sw - 1 - sx) else sx
                val idx = sprite.indexAt(srcX, sy)
                if (idx == Palettes.TRANSPARENT) continue
                val px = x + sx
                if (px < 0 || px >= width) continue
                val argb = palette.colorAt(idx)
                if ((argb ushr 24) != 0) {
                    pixels[rowOff + px] = argb
                }
            }
        }
    }
}

/**
 * Immutable indexed pixel sprite compiled from human-readable ASCII art rows.
 */
class PixelSprite(
    val width: Int,
    val height: Int,
    private val indices: ByteArray
) {
    fun indexAt(x: Int, y: Int): Int = indices[y * width + x].toInt() and 0xFF

    companion object {
        fun fromAscii(rows: List<String>, legend: Map<Char, Int>): PixelSprite {
            require(rows.isNotEmpty()) { "Sprite rows cannot be empty" }
            val w = rows[0].length
            val h = rows.size
            val data = ByteArray(w * h)
            for (y in 0 until h) {
                val row = rows[y]
                require(row.length == w) { "Row $y length ${row.length} != expected $w" }
                for (x in 0 until w) {
                    val ch = row[x]
                    val idx = legend[ch] ?: error("Unknown sprite char '$ch' at ($x, $y)")
                    data[y * w + x] = idx.toByte()
                }
            }
            return PixelSprite(w, h, data)
        }
    }
}
