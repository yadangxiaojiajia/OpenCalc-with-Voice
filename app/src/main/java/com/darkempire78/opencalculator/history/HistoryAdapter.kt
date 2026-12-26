package com.darkempire78.opencalculator.history

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.darkempire78.opencalculator.MyPreferences
import com.darkempire78.opencalculator.R
import com.darkempire78.opencalculator.calculator.parser.NumberFormatter
import com.darkempire78.opencalculator.calculator.parser.ResultAnnotation
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class HistoryAdapter(
    private var history: MutableList<History>,
    private val onHistoryRowClick: (anchor: View, historyElement: History, touchX: Float, touchY: Float) -> Unit,
    private val onHistoryNoteClick: (anchor: View, historyElement: History, touchX: Float, touchY: Float) -> Unit,
    private val onHistoryResultLongClick: (result: String) -> Unit,
    private val context: Context
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var squarePalette: Boolean = false

    private val decimalSeparatorSymbol =
        DecimalFormatSymbols.getInstance().decimalSeparator.toString()
    private val groupingSeparatorSymbol =
        DecimalFormatSymbols.getInstance().groupingSeparator.toString()

    override fun getItemViewType(position: Int): Int =
        if (history[position].isNote) VIEW_TYPE_NOTE else VIEW_TYPE_CALCULATION

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layoutId = if (viewType == VIEW_TYPE_NOTE) {
            R.layout.history_note_item
        } else {
            R.layout.history_item
        }
        val view = LayoutInflater.from(parent.context).inflate(layoutId, parent, false)
        return if (viewType == VIEW_TYPE_NOTE) {
            NoteViewHolder(view)
        } else {
            CalculationViewHolder(view)
        }
    }

    override fun getItemCount(): Int = history.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = history[position]
        when (holder) {
            is CalculationViewHolder -> holder.bind(
                item,
                if (shouldShowTime(position)) formatHistoryTime(item.time) else null
            )
            is NoteViewHolder -> holder.bind(item)
        }
    }

    /** 每个自然日只在该日第一条计算记录上显示时间；备注行不显示也不占位。 */
    private fun shouldShowTime(position: Int): Boolean {
        val currentMillis = history[position].time.toLongOrNull() ?: return false
        for (index in position - 1 downTo 0) {
            val previous = history[index]
            if (previous.isNote) continue
            val previousMillis = previous.time.toLongOrNull() ?: return true
            return !isSameDay(previousMillis, currentMillis)
        }
        return true
    }

    private fun isSameDay(firstMillis: Long, secondMillis: Long): Boolean {
        val first = Calendar.getInstance().apply { timeInMillis = firstMillis }
        val second = Calendar.getInstance().apply { timeInMillis = secondMillis }
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) &&
            first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
    }

    private fun formatHistoryTime(timeMillisText: String): String? {
        val timeMillis = timeMillisText.toLongOrNull() ?: return null
        val target = Calendar.getInstance().apply { timeInMillis = timeMillis }
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val timePart = SimpleDateFormat("HH:mm", Locale.getDefault()).format(target.time)
        val dayLabel = when {
            isSameDay(target.timeInMillis, today.timeInMillis) ->
                context.getString(R.string.history_time_today)
            isSameDay(target.timeInMillis, yesterday.timeInMillis) ->
                context.getString(R.string.history_time_yesterday)
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(target.time)
        }
        return "$dayLabel $timePart"
    }

    fun snapshot(): List<History> = history.toList()

    fun appendHistory(historyList: List<History>) {
        val start = this.history.size
        this.history.addAll(historyList)
        notifyItemRangeInserted(start, historyList.size)
    }

    fun appendOneHistoryElement(history: History) {
        this.history.add(history)
        notifyItemInserted(this.history.size - 1)
    }

    fun removeHistoryElement(position: Int) {
        if (position !in history.indices) return
        this.history.removeAt(position)
        notifyItemRemoved(position)
    }

    fun updateHistoryList() {
        this.history = MyPreferences(context).getHistory()
    }

    fun reloadHistory() {
        updateHistoryList()
        notifyDataSetChanged()
    }

    fun updateHistoryElement(historyElement: History) {
        updateHistoryList()
        val position = this.history.indexOfFirst { it.id == historyElement.id }
        if (position != -1) {
            this.history[position] = historyElement
            notifyItemChanged(position)
        }
    }

    fun removeFirstHistoryElement() {
        if (history.isEmpty()) return
        this.history.removeAt(0)
        notifyItemRemoved(0)
    }

    fun clearHistory() {
        this.history.clear()
        notifyDataSetChanged()
    }

    inner class CalculationViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val historyText: TextView = itemView.findViewById(R.id.history_item_text)
        private var resultText = ""
        private var lastTouchX = 0f
        private var lastTouchY = 0f

        init {
            historyText.setOnTouchListener { _, event ->
                if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN ||
                    event.actionMasked == android.view.MotionEvent.ACTION_MOVE
                ) {
                    lastTouchX = event.rawX
                    lastTouchY = event.rawY
                }
                false
            }
        }

        private fun formatStoredResult(result: String): String {
            val preferences = MyPreferences(context)
            val normalized = result.replace(groupingSeparatorSymbol, "")
            if (!preferences.digitGroupingEnabled) return normalized
            return NumberFormatter.format(
                normalized,
                decimalSeparatorSymbol,
                groupingSeparatorSymbol,
                useGrouping = true
            )
        }

        fun bind(historyElement: History, timeLabel: String?) {
            val calculation = historyElement.calculation
            val result = historyElement.result
            val panelColor = ContextCompat.getColor(context, R.color.square_panel_color)
            val panelTextColor = ContextCompat.getColor(context, R.color.square_panel_text_color)
            val nativePanelColor = resolveThemeColor(context, R.attr.foreground_color, R.color.foreground_color)
            val nativeTextColor = resolveThemeColor(context, R.attr.text_color, R.color.text_color)
            val nativeTimeColor = resolveThemeColor(context, R.attr.text_third_color, R.color.text_third_color)
            itemView.setBackgroundColor(if (squarePalette) panelColor else nativePanelColor)
            val timeText: TextView = itemView.findViewById(R.id.history_time_text)
            if (timeLabel == null) {
                timeText.visibility = View.GONE
            } else {
                timeText.visibility = View.VISIBLE
                timeText.text = timeLabel
                timeText.contentDescription = timeLabel
            }
            timeText.setTextColor(if (squarePalette) panelTextColor else nativeTimeColor)
            val displayResult = formatStoredResult(result)
            val annotation = ResultAnnotation.annotationForDisplay(
                displayResult,
                decimalSeparatorSymbol,
                groupingSeparatorSymbol
            )
            resultText = result
            val resultDisplayText = if (annotation == null) displayResult else "$displayResult $annotation"
            historyText.text = "$calculation = $resultDisplayText"
            historyText.contentDescription = historyText.text
            historyText.setBackgroundColor(if (squarePalette) panelColor else nativePanelColor)
            historyText.setTextColor(if (squarePalette) panelTextColor else nativeTextColor)

            historyText.setOnClickListener {
                onHistoryRowClick.invoke(itemView, historyElement, lastTouchX, lastTouchY)
            }

            historyText.setOnLongClickListener {
                if (!MyPreferences(itemView.context).longClickToCopyValue) {
                    return@setOnLongClickListener false
                }
                // 长按历史记录：只把该记录的运算结果推送到实时计算区。
                onHistoryResultLongClick.invoke(result)
                true
            }
        }
    }

    inner class NoteViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val noteText: TextView = itemView.findViewById(R.id.history_note_text)
        private var lastTouchX = 0f
        private var lastTouchY = 0f

        init {
            itemView.setOnTouchListener { _, event ->
                if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN ||
                    event.actionMasked == android.view.MotionEvent.ACTION_MOVE
                ) {
                    lastTouchX = event.rawX
                    lastTouchY = event.rawY
                }
                false
            }
        }

        fun bind(historyElement: History) {
            val panelColor = ContextCompat.getColor(context, R.color.square_panel_color)
            val noteColor = ContextCompat.getColor(context, R.color.square_note_text_color)
            val nativePanelColor = resolveThemeColor(context, R.attr.foreground_color, R.color.foreground_color)
            itemView.setBackgroundColor(if (squarePalette) panelColor else nativePanelColor)
            noteText.setBackgroundColor(if (squarePalette) panelColor else nativePanelColor)
            noteText.setTextColor(if (squarePalette) noteColor else ContextCompat.getColor(context, R.color.history_note_text_color))
            noteText.text = historyElement.note.orEmpty()
            noteText.contentDescription = noteText.text
            itemView.setOnClickListener {
                onHistoryNoteClick.invoke(itemView, historyElement, lastTouchX, lastTouchY)
            }
        }
    }

    private fun resolveThemeColor(context: Context, attrRes: Int, fallbackRes: Int): Int {
        val value = android.util.TypedValue()
        val theme = context.theme
        return if (theme.resolveAttribute(attrRes, value, true)) {
            if (value.resourceId != 0) ContextCompat.getColor(context, value.resourceId) else value.data
        } else {
            ContextCompat.getColor(context, fallbackRes)
        }
    }

    companion object {
        private const val VIEW_TYPE_CALCULATION = 0
        private const val VIEW_TYPE_NOTE = 1
    }
}


