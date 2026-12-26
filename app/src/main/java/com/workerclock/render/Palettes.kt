package com.workerclock.render

/**
 * Indexed color palette (0 = transparent).
 * Every pixel drawn on the 320x180 canvas maps through one of these tables,
 * enabling instant zero-artifact theme and night-mode palette swaps.
 */
data class Palette(
    val id: String,
    val displayName: String,
    val colors: IntArray
) {
    fun colorAt(index: Int): Int = if (index in colors.indices) colors[index] else 0
}

object Palettes {
    // Palette slot constants
    const val TRANSPARENT = 0
    const val BG_WALL = 1
    const val BG_SEAM = 2
    const val STEEL_DARK = 3
    const val STEEL_MID = 4
    const val STEEL_LIGHT = 5
    const val SOCKET_BORDER = 6
    const val SOCKET_FILL = 7
    const val BAR_EDGE = 8
    const val BAR_CORE = 9
    const val BAR_HIGHLIGHT = 10
    const val WORKER_OUTLINE = 11
    const val WORKER_SKIN = 12
    const val WORKER_HELMET = 13
    const val SPARK_BRIGHT = 14
    const val WORKER_OVERALLS = 15
    const val WORKER_VEST = 16
    const val WORKER_BOOTS = 17
    const val FLOOR_BASE = 18
    const val PROP_WOOD = 19
    const val ACCENT_WATER = 20
    const val ACCENT_MOVE = 21
    const val ACCENT_WATER_DIM = 22
    const val ACCENT_MOVE_DIM = 23
    const val ACCENT_WATER_HI = 24
    const val ACCENT_MOVE_HI = 25

    private fun rgb(hex: Int): Int = (0xFF shl 24) or (hex and 0xFFFFFF)

    val WORKSHOP_DAY = Palette(
        id = "day",
        displayName = "Workshop",
        colors = intArrayOf(
            0x00000000,         // 0: transparent
            rgb(0x10131D),      // 1: deep slate wall
            rgb(0x171C2B),      // 2: subtle wall brick seam
            rgb(0x252B3B),      // 3: steel dark
            rgb(0x3D465E),      // 4: steel mid
            rgb(0x5E6B8A),      // 5: steel highlight
            rgb(0x1F2536),      // 6: unlit socket border
            rgb(0x151924),      // 7: unlit socket interior
            rgb(0xE07A16),      // 8: bar outer bevel (warm orange-amber)
            rgb(0xFFAE2B),      // 9: bar glowing core
            rgb(0xFFF3B0),      // 10: bar bright highlight
            rgb(0x090B10),      // 11: worker dark outline
            rgb(0xF1C29B),      // 12: skin
            rgb(0xFFD22B),      // 13: yellow construction helmet
            rgb(0xFFFFFF),      // 14: bright spark / steam / helmet lamp
            rgb(0x2B3344),      // 15: dark slate technician utility suit / pants
            rgb(0xE86A17),      // 16: high-vis safety jacket
            rgb(0x3A2E2B),      // 17: heavy work boots / toolbelt
            rgb(0x1D2230),      // 18: concrete floor
            rgb(0x8C5A34),      // 19: wood bench / tabby stripes / mug
            rgb(0x4FA8C8),      // 20: reminder water accent (muted steel-teal)
            rgb(0x68B878),      // 21: reminder move accent (workshop sage)
            rgb(0x1B4354),      // 22: reminder water dim
            rgb(0x22462B),      // 23: reminder move dim
            rgb(0xA6DFF0),      // 24: reminder water highlight
            rgb(0xB2E6BC)       // 25: reminder move highlight
        )
    )

    val NIGHT_AMBER = Palette(
        id = "night_amber",
        displayName = "Night Amber",
        colors = intArrayOf(
            0x00000000,
            rgb(0x000000),      // Pure OLED black background
            rgb(0x0A0704),
            rgb(0x1A1108),
            rgb(0x2E1E0F),
            rgb(0x472E16),
            rgb(0x170F07),
            rgb(0x0C0804),
            rgb(0x7A3D08),
            rgb(0xBD6513),
            rgb(0xE89B3C),
            rgb(0x050301),
            rgb(0x7A5438),
            rgb(0xB87A1E),
            rgb(0xF5BE62),
            rgb(0x3D2614),
            rgb(0x8A4315),
            rgb(0x2B190C),
            rgb(0x120B05),
            rgb(0x4D2F16),
            rgb(0xE8A348),
            rgb(0xD97724),
            rgb(0x4A2B0A),
            rgb(0x3B1E08),
            rgb(0xFFD089),
            rgb(0xF5B572)
        )
    )

    val NIGHT_RED = Palette(
        id = "night_red",
        displayName = "Night Red",
        colors = intArrayOf(
            0x00000000,
            rgb(0x000000),      // Pure OLED black background
            rgb(0x0A0303),
            rgb(0x1C0808),
            rgb(0x330E0E),
            rgb(0x4D1717),
            rgb(0x1A0707),
            rgb(0x0D0303),
            rgb(0x781414),
            rgb(0xB82020),
            rgb(0xE64949),
            rgb(0x050101),
            rgb(0x7A3535),
            rgb(0xA62B2B),
            rgb(0xFF7A7A),
            rgb(0x3D1212),
            rgb(0x801D1D),
            rgb(0x260A0A),
            rgb(0x120505),
            rgb(0x471515),
            rgb(0xE86A6A),
            rgb(0xD9483B),
            rgb(0x471212),
            rgb(0x3D100C),
            rgb(0xFFA5A5),
            rgb(0xFF948A)
        )
    )

    val RETRO_PHOSPHOR = Palette(
        id = "phosphor",
        displayName = "Phosphor",
        colors = intArrayOf(
            0x00000000,
            rgb(0x040A06),
            rgb(0x08140C),
            rgb(0x102918),
            rgb(0x1B4528),
            rgb(0x2B6B3E),
            rgb(0x0F2617),
            rgb(0x07140B),
            rgb(0x28994E),
            rgb(0x4CE07A),
            rgb(0xB8FFCC),
            rgb(0x020603),
            rgb(0x63C282),
            rgb(0x8CF5AE),
            rgb(0xD9FFE4),
            rgb(0x1E5732),
            rgb(0x338A50),
            rgb(0x12331E),
            rgb(0x0C1F12),
            rgb(0x236138),
            rgb(0x5CE6C6),
            rgb(0x8CF564),
            rgb(0x104237),
            rgb(0x1C4212),
            rgb(0xC2FFF0),
            rgb(0xD9FFC2)
        )
    )

    val ALL: List<Palette> = listOf(WORKSHOP_DAY, NIGHT_AMBER, NIGHT_RED, RETRO_PHOSPHOR)

    fun byId(id: String): Palette = ALL.firstOrNull { it.id == id } ?: WORKSHOP_DAY
}
