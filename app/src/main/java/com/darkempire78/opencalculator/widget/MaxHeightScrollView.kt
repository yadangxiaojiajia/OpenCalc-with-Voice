package com.darkempire78.opencalculator.widget

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** 可限制最大高度的 ScrollView：内容少时自适应高度，超过 maxHeight 后内部滚动。 */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.scrollViewStyle
) : ScrollView(context, attrs, defStyleAttr) {

    /** 最大高度（px）；<=0 表示不限制。 */
    var maxHeight: Int = 0
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (maxHeight > 0 && measuredHeight > maxHeight) {
            setMeasuredDimension(measuredWidth, maxHeight)
        }
    }
}
