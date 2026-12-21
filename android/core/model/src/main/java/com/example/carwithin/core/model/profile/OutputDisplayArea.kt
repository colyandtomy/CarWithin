package com.example.carwithin.core.model.profile

/** Margins (pixels) kept clear around the instrument canvas. Pure model, no Android imports. */
data class OutputDisplayArea(val left: Int = 0, val right: Int = 0, val top: Int = 0, val bottom: Int = 0) {
    fun encode() = "$left,$right,$top,$bottom"

    fun bounded(width: Int, height: Int): OutputDisplayArea {
        val left = left.coerceIn(0, width - MIN_SIZE)
        val top = top.coerceIn(0, height - MIN_SIZE)
        return OutputDisplayArea(
            left,
            right.coerceIn(0, width - MIN_SIZE - left),
            top,
            bottom.coerceIn(0, height - MIN_SIZE - top),
        )
    }

    companion object {
        const val MIN_SIZE = 64

        fun decode(value: String?): OutputDisplayArea {
            val margins = value?.split(",")?.mapNotNull(String::toIntOrNull)
            return if (margins?.size == 4) OutputDisplayArea(margins[0], margins[1], margins[2], margins[3])
            else OutputDisplayArea()
        }
    }
}
