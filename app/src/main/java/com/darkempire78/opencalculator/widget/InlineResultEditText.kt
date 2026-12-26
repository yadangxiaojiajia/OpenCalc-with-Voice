package com.darkempire78.opencalculator.widget

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Context.CLIPBOARD_SERVICE
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Toast
import androidx.appcompat.widget.AppCompatEditText
import com.darkempire78.opencalculator.MyPreferences
import com.darkempire78.opencalculator.R

/**
 * 计算显示输入框：
 * - 文本本身仍是“计算过程”（保持原有编辑/光标/取值逻辑不变）；
 * - 计算结果作为后缀直接绘制在表达式最后一行末尾（例如 "12+3 = 15"）；
 * - 当前行剩余宽度放不下时，后缀整体/分段换行；后缀本身超宽时也会逐行折行；
 * - 后缀不参与 EditText 的文本内容，因此不会影响光标、选择、复制计算过程等行为。
 */
class InlineResultEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    var resultText: CharSequence = ""
        set(value) {
            if (field.toString() != value.toString()) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    /** 仅用于显示的中文量级备注，如 "(万)"；不写入结果纯文本。 */
    var resultAnnotation: CharSequence = ""
        set(value) {
            if (field.toString() != value.toString()) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    /** 结果前是否显示 "="（普通数值结果显示 " = "，错误/提示信息只留间隔）。 */
    var showEqualsSign: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var resultColor: Int = 0xFF808080.toInt()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val suffixPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val suffixRect = RectF()
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    /** 一段待绘制的后缀：文本 + 在 Layout 坐标系中的起始 x。 */
    private data class SuffixSegment(val text: String, val x: Float, val sharesLastLine: Boolean)

    private fun buildSuffix(): String {
        val annotation = resultAnnotation.toString()
        if (resultText.isEmpty()) {
            if (annotation.isEmpty()) return ""
            return if (showEqualsSign) " = $annotation" else "  $annotation"
        }
        val displayedResult = if (annotation.isEmpty()) {
            resultText.toString()
        } else {
            "$resultText $annotation"
        }
        return if (showEqualsSign) " = $displayedResult" else "  $displayedResult"
    }

    private fun syncPaint() {
        suffixPaint.textSize = textSize
        suffixPaint.typeface = typeface
        suffixPaint.color = resultColor
    }

    private fun lineHeightOf(layout: Layout, line: Int): Int =
        layout.getLineBottom(line) - layout.getLineTop(line)

    /** 从 text 开头起，返回能放进 maxWidth 的最大字符数（至少 1，若 maxWidth 过小返回 0）。 */
    private fun fitChars(text: String, maxWidth: Float): Int {
        if (maxWidth <= 0f) return 0
        if (suffixPaint.measureText(text) <= maxWidth + 0.5f) return text.length
        for (i in text.length - 1 downTo 1) {
            if (suffixPaint.measureText(text, 0, i) <= maxWidth + 0.5f) return i
        }
        return if (suffixPaint.measureText(text, 0, 1) <= maxWidth + 0.5f) 1 else 0
    }

    /**
     * 计算后缀的折行布局：
     * 左对齐：先尝试紧跟在表达式最后一行末尾；放不下时先填满最后一行剩余宽度，再逐行占满整行。
     * 右对齐：后缀作为整体与表达式最后一行一起靠右；放不下时整体换到新行并靠右，超宽时再分段。
     */
    private fun layoutSuffix(layout: Layout, suffix: String): List<SuffixSegment> {
        val last = layout.lineCount - 1
        if (last < 0) return emptyList()
        val layoutWidth = layout.width.toFloat()
        if (layoutWidth <= 0f) return emptyList()
        val segments = ArrayList<SuffixSegment>(2)
        val totalWidth = suffixPaint.measureText(suffix)

        if (isRightAligned(layout)) {
            val lastLineWidth = layout.getLineWidth(last)
            if (lastLineWidth + totalWidth <= layoutWidth + 0.5f) {
                segments.add(SuffixSegment(suffix, layoutWidth - totalWidth, true))
                return segments
            }

            var remaining = suffix
            while (remaining.isNotEmpty()) {
                val fit = fitChars(remaining, layoutWidth)
                val take = if (fit <= 0) 1 else fit
                val part = remaining.substring(0, take)
                val partWidth = suffixPaint.measureText(part)
                segments.add(SuffixSegment(part, layoutWidth - partWidth, false))
                remaining = remaining.substring(take)
            }
            return segments
        }

        val lastLineRight = layout.getLineLeft(last) + layout.getLineWidth(last)
        if (lastLineRight + totalWidth <= layoutWidth + 0.5f) {
            segments.add(SuffixSegment(suffix, lastLineRight, true))
            return segments
        }

        var remaining = suffix
        val firstAvail = layoutWidth - lastLineRight
        val firstFit = fitChars(remaining, firstAvail)
        if (firstFit > 0) {
            segments.add(SuffixSegment(remaining.substring(0, firstFit), lastLineRight, true))
            remaining = remaining.substring(firstFit)
        }
        while (remaining.isNotEmpty()) {
            val fit = fitChars(remaining, layoutWidth)
            val take = if (fit <= 0) 1 else fit
            segments.add(SuffixSegment(remaining.substring(0, take), 0f, false))
            remaining = remaining.substring(take)
        }
        return segments
    }

    /** 后缀需要额外占用的行数（不含表达式最后一行）。 */
    private fun extraLineCount(segments: List<SuffixSegment>): Int =
        segments.count { !it.sharesLastLine }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val suffix = buildSuffix()
        if (suffix.isEmpty()) return
        val textLayout = layout ?: return
        if (textLayout.lineCount <= 0) return
        syncPaint()
        val segments = layoutSuffix(textLayout, suffix)
        val extraLines = extraLineCount(segments)
        if (extraLines > 0) {
            val lineHeight = lineHeightOf(textLayout, textLayout.lineCount - 1)
            setMeasuredDimension(measuredWidth, measuredHeight + extraLines * lineHeight)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val suffix = buildSuffix()
        val textLayout = layout
        if (suffix.isEmpty() || textLayout == null || textLayout.lineCount <= 0) {
            super.onDraw(canvas)
            if (suffix.isEmpty()) suffixRect.setEmpty()
            return
        }
        syncPaint()
        val segments = layoutSuffix(textLayout, suffix)
        if (segments.isEmpty()) {
            super.onDraw(canvas)
            suffixRect.setEmpty()
            return
        }

        val last = textLayout.lineCount - 1
        val rightAligned = isRightAligned(textLayout)
        val sharedSegment = if (rightAligned) {
            segments.firstOrNull { it.sharesLastLine }
        } else {
            null
        }
        val shiftLastLine = if (sharedSegment != null) {
            suffixPaint.measureText(sharedSegment.text)
        } else {
            0f
        }

        if (shiftLastLine > 0f) {
            // 右对齐且过程与结果同行：把表达式最后一行向左让出结果后缀的宽度，
            // 使“过程 + 后缀”作为一个整体贴着内容区右边缘。
            val originY = extendedPaddingTop.toFloat()
            val lastLineTop =
                (originY + textLayout.getLineTop(last)).coerceAtLeast(scrollY.toFloat())
            val clipLeft = scrollX.toFloat()
            val clipRight = (scrollX + width).toFloat()
            val clipBottom = (scrollY + height).toFloat()

            var save = canvas.save()
            canvas.clipRect(clipLeft, scrollY.toFloat(), clipRight, lastLineTop)
            super.onDraw(canvas)
            canvas.restoreToCount(save)

            save = canvas.save()
            canvas.clipRect(clipLeft, lastLineTop, clipRight, clipBottom)
            canvas.translate(-shiftLastLine, 0f)
            super.onDraw(canvas)
            canvas.restoreToCount(save)
        } else {
            super.onDraw(canvas)
        }

        val originX = compoundPaddingLeft.toFloat()
        val originY = extendedPaddingTop.toFloat()
        val lineHeight = lineHeightOf(textLayout, last)
        val ascentInLine = textLayout.getLineBaseline(last) - textLayout.getLineTop(last)
        val lastBaseline = originY + textLayout.getLineBaseline(last)
        val newLineTop = originY + textLayout.height
        val fm = suffixPaint.fontMetrics

        var newLineIndex = 0
        var first = true
        for (seg in segments) {
            val baseline: Float
            val x: Float
            val segWidth = suffixPaint.measureText(seg.text)
            if (seg.sharesLastLine) {
                baseline = lastBaseline
                x = originX + seg.x.coerceAtLeast(0f)
            } else {
                baseline = newLineTop + ascentInLine + newLineIndex * lineHeight
                newLineIndex++
                x = originX + seg.x.coerceAtLeast(0f)
            }
            canvas.drawText(seg.text, x, baseline, suffixPaint)
            if (first) {
                suffixRect.set(x, baseline + fm.ascent, x + segWidth, baseline + fm.descent)
                first = false
            } else {
                suffixRect.union(x, baseline + fm.ascent, x + segWidth, baseline + fm.descent)
            }
        }
    }

    private fun isRightAligned(layout: Layout): Boolean {
        if (layout.alignment == Layout.Alignment.ALIGN_OPPOSITE) return true
        if (layout.alignment == Layout.Alignment.ALIGN_NORMAL ||
            layout.alignment == Layout.Alignment.ALIGN_CENTER
        ) {
            return false
        }
        val absoluteGravity = Gravity.getAbsoluteGravity(gravity, layoutDirection)
        return (absoluteGravity and Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        lastTouchX = event.x
        lastTouchY = event.y
        return super.onTouchEvent(event)
    }

    override fun performLongClick(): Boolean {
        // 长按结果后缀区域：按“长按复制结果”设置复制结果
        if (resultText.isNotEmpty() && !suffixRect.isEmpty &&
            suffixRect.contains(lastTouchX, lastTouchY) &&
            MyPreferences(context).longClickToCopyValue
        ) {
            val clipboardManager = context.getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboardManager.setPrimaryClip(
                ClipData.newPlainText(R.string.copied_result.toString(), resultText)
            )
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                Toast.makeText(context, R.string.value_copied, Toast.LENGTH_SHORT).show()
            }
            return true
        }
        return super.performLongClick()
    }
}
