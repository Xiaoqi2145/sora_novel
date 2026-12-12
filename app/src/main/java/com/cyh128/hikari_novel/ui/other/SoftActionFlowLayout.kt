package com.cyh128.hikari_novel.ui.other

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * Small wrapping row for compact action buttons.
 *
 * Material's ChipGroup is intentionally restricted to Chip children, while the
 * detail page needs MaterialButton controls with the same flowing layout.
 */
class SoftActionFlowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    private val horizontalGap = resources.getDimensionPixelSize(
        com.cyh128.hikari_novel.R.dimen.gi_space_sm
    )
    private val verticalGap = resources.getDimensionPixelSize(
        com.cyh128.hikari_novel.R.dimen.gi_space_sm
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec)
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val maxContentWidth = if (widthMode == MeasureSpec.UNSPECIFIED) {
            Int.MAX_VALUE
        } else {
            availableWidth - paddingLeft - paddingRight
        }.coerceAtLeast(0)

        var rowWidth = 0
        var rowHeight = 0
        var contentWidth = 0
        var contentHeight = 0

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue

            measureChildWithMargins(
                child,
                MeasureSpec.makeMeasureSpec(maxContentWidth, MeasureSpec.AT_MOST),
                0,
                heightMeasureSpec,
                0
            )
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            val nextWidth = if (rowWidth == 0) childWidth else rowWidth + horizontalGap + childWidth

            if (rowWidth > 0 && nextWidth > maxContentWidth) {
                contentWidth = maxOf(contentWidth, rowWidth)
                contentHeight += rowHeight + verticalGap
                rowWidth = childWidth
                rowHeight = childHeight
            } else {
                rowWidth = nextWidth
                rowHeight = maxOf(rowHeight, childHeight)
            }
        }

        if (rowWidth > 0) {
            contentWidth = maxOf(contentWidth, rowWidth)
            contentHeight += rowHeight
        }

        val desiredWidth = contentWidth + paddingLeft + paddingRight
        val desiredHeight = contentHeight + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val availableWidth = right - left - paddingLeft - paddingRight
        var x = paddingLeft
        var y = paddingTop
        var rowHeight = 0

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue

            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            if (x > paddingLeft && x + childWidth > paddingLeft + availableWidth) {
                x = paddingLeft
                y += rowHeight + verticalGap
                rowHeight = 0
            }

            child.layout(x, y, x + childWidth, y + childHeight)
            x += childWidth + horizontalGap
            rowHeight = maxOf(rowHeight, childHeight)
        }
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(attrs: AttributeSet): LayoutParams =
        LayoutParams(context, attrs)

    override fun checkLayoutParams(params: LayoutParams): Boolean =
        params is MarginLayoutParams

    override fun generateLayoutParams(params: LayoutParams): LayoutParams =
        MarginLayoutParams(params)
}
