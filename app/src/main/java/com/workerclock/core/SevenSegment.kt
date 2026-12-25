package com.workerclock.core

enum class BarOrientation {
    HORIZONTAL,
    VERTICAL
}

/**
 * Standard 7-segment display positions:
 *   --A--
 *  |     |
 *  F     B
 *  |     |
 *   --G--
 *  |     |
 *  E     C
 *  |     |
 *   --D--
 */
enum class SegmentId(val bit: Int, val orientation: BarOrientation) {
    A(0, BarOrientation.HORIZONTAL),
    B(1, BarOrientation.VERTICAL),
    C(2, BarOrientation.VERTICAL),
    D(3, BarOrientation.HORIZONTAL),
    E(4, BarOrientation.VERTICAL),
    F(5, BarOrientation.VERTICAL),
    G(6, BarOrientation.HORIZONTAL);

    val bitMask: Int get() = 1 shl bit
}

data class SlotId(
    val digitIndex: Int,
    val segment: SegmentId
)

object SevenSegment {
    // Bit order: bit 0 = A, 1 = B, 2 = C, 3 = D, 4 = E, 5 = F, 6 = G
    private val DIGIT_MASKS = intArrayOf(
        // 0: A B C D E F
        0b0111111,
        // 1: B C
        0b0000110,
        // 2: A B D E G
        0b1011011,
        // 3: A B C D G
        0b1001111,
        // 4: B C F G
        0b1100110,
        // 5: A C D F G
        0b1101101,
        // 6: A C D E F G
        0b1111101,
        // 7: A B C
        0b0000111,
        // 8: A B C D E F G
        0b1111111,
        // 9: A B C D F G
        0b1101111
    )

    fun maskFor(digit: Int?): Int {
        if (digit == null) return 0
        require(digit in 0..9) { "Digit must be 0..9 or null, got $digit" }
        return DIGIT_MASKS[digit]
    }

    fun activeSegments(digit: Int?): Set<SegmentId> {
        val mask = maskFor(digit)
        return SegmentId.values().filterTo(LinkedHashSet()) { (mask and it.bitMask) != 0 }
    }

    fun activeSlots(digits: List<Int?>): Set<SlotId> {
        val result = LinkedHashSet<SlotId>()
        for (i in digits.indices) {
            val mask = maskFor(digits[i])
            for (seg in SegmentId.values()) {
                if ((mask and seg.bitMask) != 0) {
                    result.add(SlotId(i, seg))
                }
            }
        }
        return result
    }
}
