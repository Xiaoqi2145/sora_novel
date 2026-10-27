package com.cyh128.hikari_novel.ui.other

/** Pure responsive span policy shared by all novel grids. */
object NovelGridSpanPolicy {
    const val PHONE_SPAN_COUNT = 3
    // Only extreme split-screen widths fall back to two columns; regular phones stay at three.
    private const val PHONE_MIN_SPAN_COUNT = 2
    private const val PHONE_MIN_CELL_WIDTH_DP = 92
    private const val TABLET_MIN_SPAN_COUNT = 2
    private const val TABLET_MAX_SPAN_COUNT = 8
    private const val ITEM_GUTTER_DP = 6
    private const val DEFAULT_MIN_CELL_WIDTH_DP = 152
    // Below this width a third column would be narrower than the two-column fallback.
    private const val PHONE_THREE_COLUMN_MIN_WIDTH_DP =
        PHONE_MIN_CELL_WIDTH_DP * PHONE_SPAN_COUNT + ITEM_GUTTER_DP * (PHONE_SPAN_COUNT - 1)

    fun spanCount(
        availableWidthDp: Int,
        isTablet: Boolean,
        minCellWidthDp: Int = DEFAULT_MIN_CELL_WIDTH_DP,
        itemGutterDp: Int = ITEM_GUTTER_DP
    ): Int {
        if (!isTablet) {
            if (availableWidthDp <= 0) return PHONE_MIN_SPAN_COUNT
            return if (availableWidthDp >= PHONE_THREE_COLUMN_MIN_WIDTH_DP) {
                PHONE_SPAN_COUNT
            } else {
                PHONE_MIN_SPAN_COUNT
            }
        }
        if (availableWidthDp <= 0) return TABLET_MIN_SPAN_COUNT
        val cellWithGutters = (minCellWidthDp + itemGutterDp * 2).coerceAtLeast(1)
        val count = (availableWidthDp + itemGutterDp) / cellWithGutters
        return count.coerceIn(TABLET_MIN_SPAN_COUNT, TABLET_MAX_SPAN_COUNT)
    }
}
