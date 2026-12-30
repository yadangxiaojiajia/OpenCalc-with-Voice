package com.darkempire78.opencalculator.activities

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.DialogInterface
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.darkempire78.opencalculator.MyPreferences
import com.darkempire78.opencalculator.R
import com.darkempire78.opencalculator.Themes
import com.darkempire78.opencalculator.calculator.Calculator
import com.darkempire78.opencalculator.calculator.division_by_0
import com.darkempire78.opencalculator.calculator.domain_error
import com.darkempire78.opencalculator.calculator.is_infinity
import com.darkempire78.opencalculator.calculator.parser.Expression
import com.darkempire78.opencalculator.calculator.parser.NumberFormatter
import com.darkempire78.opencalculator.calculator.parser.ResultAnnotation
import com.darkempire78.opencalculator.calculator.require_real_number
import com.darkempire78.opencalculator.calculator.syntax_error
import com.darkempire78.opencalculator.databinding.ActivityMainBinding
import com.darkempire78.opencalculator.history.History
import com.darkempire78.opencalculator.history.HistoryAdapter
import com.darkempire78.opencalculator.history.HistoryArchive
import com.darkempire78.opencalculator.util.LocalVoiceSpeaker
import com.darkempire78.opencalculator.util.NumberSpeaker
import com.darkempire78.opencalculator.util.ScientificMode
import com.darkempire78.opencalculator.util.ScientificModeTypes
import com.darkempire78.opencalculator.widget.InlineResultEditText
import com.darkempire78.opencalculator.widget.MaxHeightScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.abs


var currentTheme: Int = 0

class MainActivity : AppCompatActivity() {
    private lateinit var view: View

    private val decimalSeparatorSymbol =
        DecimalFormatSymbols.getInstance().decimalSeparator.toString()
    private val groupingSeparatorSymbol =
        DecimalFormatSymbols.getInstance().groupingSeparator.toString()

    private var scientificModeType = ScientificModeTypes.NOT_ACTIVE

    private var isInvButtonClicked = false
    private var isEqualLastAction = false
    private var isDegreeModeActivated = true // Set degree by default
    private var errorStatusOld = false

    private var calculationResult = BigDecimal.ZERO

    // 记录上次同步到历史列表的偏好快照，避免每次 onResume 都无谓地解析/重写历史
    private var lastLoadedHistoryRaw: String? = null
    private var lastLoadedHistorySize: String? = null

    private lateinit var itemTouchHelper: ItemTouchHelper
    private var fullscreenItemTouchHelper: ItemTouchHelper? = null
    private var historyActionPopup: PopupWindow? = null
    private var pureResultText: CharSequence = ""
    private var historyExpansionAnimator: ValueAnimator? = null

    private lateinit var binding: ActivityMainBinding
    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var historyLayoutMgr: LinearLayoutManager

    /** 本地语音播报（AudioTrack + assets PCM，离线）；首次播报时创建。 */
    private var voiceSpeaker: LocalVoiceSpeaker? = null

    /** 实时计算输入框：竖屏与横屏布局统一使用内联结果控件 InlineResultEditText。 */
    private val inputField: android.widget.EditText
        get() = binding.inlineInput

    // ---- 计算区（键盘区）高度策略 ----
    // 基准：科学模式开启（ACTIVE）时底部 5 行普通运算符按键的实际高度（动态测量，不写死 dp）。
    // 关闭科学模式（NOT_ACTIVE / OFF）时，普通按键保持该基准高度，不随面板拉伸；
    // 多出来的空间让给上方显示区（resultDisplay 区域向下延伸到键盘区顶部）。
    private data class KeypadBaseline(
        val contentWidth: Int,
        val contentHeight: Int,
        val paddingTop: Int,
        val paddingBottom: Int,
        val basicHeights: IntArray,
        val basicTopMargins: IntArray,
        val basicBottomMargins: IntArray,
        val activeTotalHeight: Int,
        val compactTotalHeight: Int
    )

    private val ACTIVE_GUIDE_PERCENT = 0.26f
    private var keypadBaseline: KeypadBaseline? = null
    private var keypadCompactApplied = false
    private var keypadPreDrawListener: ViewTreeObserver.OnPreDrawListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // 在 inflate 之前应用日夜模式，避免主题切换重建时 ?attr/ 解析失败导致控件闪烁
        Themes(this).applyDayNightOverride()
        super.onCreate(savedInstanceState)

        //keeping screen on
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )

        // Themes
        val themes = Themes(this)
        setTheme(themes.getTheme())
        currentTheme = themes.getTheme()

        binding = ActivityMainBinding.inflate(layoutInflater)
        view = binding.root

        // 实时计算区最多显示约 3 行，超出后内部滚动，避免挤压历史记录区
        (binding.displayScrollView as? MaxHeightScrollView)?.maxHeight =
            (128 * resources.displayMetrics.density).toInt()

        // Fix view for SDK 35
        fixView()

        setContentView(view)

        // Disable the keyboard on display EditText
        inputField.showSoftInputOnFocus = false

        // https://www.geeksforgeeks.org/how-to-detect-long-press-in-android/
        binding.backspaceButton.setOnLongClickListener {
            inputField.setText("")
            applyResultText("")
            true
        }

        // Long click to view popup options for double and triple zeroes
        binding.zeroButton.setOnLongClickListener {
            showPopupMenu(binding.zeroButton)
            true
        }

        // Set default animations and disable the fade out default animation
        // https://stackoverflow.com/questions/19943466/android-animatelayoutchanges-true-what-can-i-do-if-the-fade-out-effect-is-un
        val lt = LayoutTransition()
        lt.disableTransitionType(LayoutTransition.DISAPPEARING)
        binding.tableLayout.layoutTransition = lt

        // Set decimalSeparator
        binding.pointButton.setImageResource(if (decimalSeparatorSymbol == ",") R.drawable.comma else R.drawable.dot)

        // Set history
        // 竖屏：历史从底部向上堆叠（贴近实时计算区），旧记录在上、新记录追加在下方；
        // 横屏：历史从顶部向下排列，最新记录在最上方，旧记录在下方，超出历史区高度后旧记录移出可视区。
        val isLandscapeLayout =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        historyLayoutMgr = LinearLayoutManager(
            this,
            LinearLayoutManager.VERTICAL,
            isLandscapeLayout
        ).apply {
            stackFromEnd = true
        }
        binding.historyRecylcleView.layoutManager = historyLayoutMgr
        historyAdapter = HistoryAdapter(
            mutableListOf(),
            { anchor, historyElement, touchX, touchY ->
                showHistoryActionBubble(anchor, historyElement, touchX, touchY)
            },
            { anchor, noteElement, touchX, touchY ->
                showHistoryNoteActionBubble(anchor, noteElement, touchX, touchY)
            },
            { result ->
                pushHistoryResultToCalculation(result)
            },
            this
        )
        syncHistoryWithPreferences(force = true)
        binding.historyRecylcleView.adapter = historyAdapter

        binding.fullscreenHistoryRecyclerView?.let { recyclerView ->
            recyclerView.layoutManager = LinearLayoutManager(
                this,
                LinearLayoutManager.VERTICAL,
                false
            ).apply {
                stackFromEnd = true
            }
            recyclerView.adapter = historyAdapter
        }
        binding.voiceFab?.setOnClickListener { toggleVoiceFromFab() }
        binding.layoutSwapFab?.setOnClickListener { toggleLandscapeKeypadSide() }
        applyLandscapeKeypadSide()
        updateVoiceFabState()
        installHistoryPullGesture()
        installFullscreenHistoryDismissGesture()
        installHistoryArchiveButtons()

        setSwipeTouchHelperForRecyclerView()
        scrollHistoryToBottom()

        // Disable history list if setting enabled (计算区面板保持可用)
        checkEmptyHistoryForNoHistoryLabel()


        // Prevent the phone from sleeping (if option enabled)
        if (MyPreferences(this).preventPhoneFromSleepingMode) {
            view.keepScreenOn = true
        }

        // use radians instead of degrees by default (if option enabled)
        if (MyPreferences(this).useRadiansByDefault) {
            toggleDegreeMode()
        }

        // Check backspace location preference
        checkBackspacePosition()

        // Focus by default
        inputField.requestFocus()

        // Makes the input take the whole width of the screen by default
        // 横屏分栏布局下输入框宽度跟随显示栏，不再按整屏宽度设置 minWidth
        if (binding.layoutSwapFab == null) {
            val screenWidthPX = resources.displayMetrics.widthPixels
            inputField.minWidth =
                screenWidthPX - (inputField.paddingRight + inputField.paddingLeft) // remove the paddingHorizontal
        } else {
            inputField.minWidth = 0
        }

        // Do not clear after equal button if you move the cursor
        inputField.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun sendAccessibilityEvent(host: View, eventType: Int) {
                super.sendAccessibilityEvent(host, eventType)
                if (eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
                    isEqualLastAction = false
                }
                if (!inputField.isCursorVisible) {
                    inputField.isCursorVisible = true
                }
            }
        }

        // 文本/结果换行导致高度变化时，实时计算区自动滚动到底部
        inputField.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                scrollDisplayToBottom()
            }
        }

        // 内联结果后缀颜色（默认次要文字色；长按后缀复制由 InlineResultEditText 处理）
        (binding.inlineInput)?.resultColor =
            ContextCompat.getColor(this, R.color.text_second_color)

        // Handle changes into input to update resultDisplay
        inputField.addTextChangedListener(object : TextWatcher {
            private var beforeTextLength = 0

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                beforeTextLength = s?.length ?: 0
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                // 输入内容变化时先清除旧备注，避免异步计算期间短暂显示上一条结果的量级。
                pureResultText = ""
                val inline = binding.inlineInput
                inline.resultText = ""
                inline.resultAnnotation = ""
                updateResultDisplay()
            }

            override fun afterTextChanged(s: Editable?) {
                scrollDisplayToBottom()
            }
        })

        // Close the history panel if the user use the back button else close the app
        // https://developer.android.com/guide/navigation/navigation-custom-back#kotlin
        this.onBackPressedDispatcher.addCallback(this) {
            if (isHistoryExpansionVisible()) collapseHistoryExpansion() else finish()
        }

    }

    private fun handleOnLockScreenAppStatus(canShow: Boolean) {
        if (canShow) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        }else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(false)
                setTurnScreenOn(false)
            }else {
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        }
    }

    // Displays a popup menu with options to insert double zeros ("00") or triple zeros ("000") into the specified EditText when the zero button is long-pressed.
    private fun showPopupMenu(zeroButton: Button) {
        val popupMenu = PopupMenu(this, zeroButton)
        popupMenu.menuInflater.inflate(R.menu.popup_menu_zero, popupMenu.menu)
        popupMenu.setOnMenuItemClickListener { menuItem: MenuItem ->
            when (menuItem.itemId) {
                R.id.option_double_zero -> {
                    updateDisplay(view, "00")
                    true
                }
                R.id.option_triple_zero -> {
                    updateDisplay(view, "000")
                    true
                }
                else -> false
            }
        }
        popupMenu.show()

    }

    private fun setSwipeTouchHelperForRecyclerView() {
        itemTouchHelper = ItemTouchHelper(createHistorySwipeCallback())
        itemTouchHelper.attachToRecyclerView(binding.historyRecylcleView)

        binding.fullscreenHistoryRecyclerView?.let { recyclerView ->
            fullscreenItemTouchHelper = ItemTouchHelper(createHistorySwipeCallback()).also {
                it.attachToRecyclerView(recyclerView)
            }
        }
    }

    private fun createHistorySwipeCallback(): ItemTouchHelper.SimpleCallback =
        object :
            ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                return false
            }
            override fun isItemViewSwipeEnabled(): Boolean {
                return MyPreferences(this@MainActivity).deleteHistoryOnSwipe
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return
                historyAdapter.removeHistoryElement(position)
                checkEmptyHistoryForNoHistoryLabel()
                deleteElementFromHistory(position)
            }
        }

    private fun dismissHistoryActionPopup() {
        historyActionPopup?.dismiss()
        historyActionPopup = null
    }

    private fun handleHistoryAction(actionId: Int, historyElement: History, anchor: View) {
        when (actionId) {
            R.id.history_action_insert_note -> {
                dismissHistoryActionPopup()
                showHistoryNoteDialog(historyElement)
            }
            R.id.history_action_segment_sum -> {
                dismissHistoryActionPopup()
                val values = computeSegmentValues(historyElement)
                showHistorySumResultBubble(
                    anchor,
                    getString(R.string.history_sum_segment_title),
                    values,
                    values.fold(BigDecimal.ZERO, BigDecimal::add)
                )
            }
            R.id.history_action_all_sum -> {
                dismissHistoryActionPopup()
                val values = computeAllHistoryValues()
                showHistorySumResultBubble(
                    anchor,
                    getString(R.string.history_sum_all_title),
                    values,
                    values.fold(BigDecimal.ZERO, BigDecimal::add)
                )
            }
            R.id.history_action_copy_row -> {
                copyHistoryRow(historyElement)
                dismissHistoryActionPopup()
            }
            R.id.history_action_copy_all -> {
                copyAllHistory()
                dismissHistoryActionPopup()
            }
            R.id.history_action_delete_row -> {
                dismissHistoryActionPopup()
                deleteHistoryRowById(historyElement.id)
            }
            R.id.history_action_clear_all -> {
                dismissHistoryActionPopup()
                clearAllHistoryFromBubble()
            }
            else -> dismissHistoryActionPopup()
        }
    }

    private fun showHistoryNoteDialog(historyElement: History, editMode: Boolean = false) {
        val dialogView = layoutInflater.inflate(R.layout.history_note_dialog, null)
        val input = dialogView.findViewById<EditText>(R.id.history_note_input)
        if (editMode) {
            input.setText(historyElement.note.orEmpty())
            input.setSelection(input.text.length)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(
                if (editMode) R.string.history_note_edit_dialog_title
                else R.string.history_note_dialog_title
            )
            .setView(dialogView)
            .setNeutralButton(R.string.history_note_insert_datetime, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                insertDateTimeAtCursor(input)
            }
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val note = input.text?.toString()?.trim().orEmpty()
                if (note.isEmpty()) {
                    input.error = getString(R.string.history_note_empty_error)
                } else {
                    if (editMode) {
                        updateHistoryNote(historyElement.id, note)
                    } else {
                        insertHistoryNoteAbove(historyElement, note)
                    }
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    // 在备注输入框当前光标位置插入“日期+时间”，例如：2026年10月1号19:45
    private fun insertDateTimeAtCursor(input: EditText) {
        val calendar = Calendar.getInstance()
        val stamp = getString(
            R.string.history_note_datetime_format,
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE)
        )
        val editable = input.text ?: return
        val selectionStart = input.selectionStart
        val selectionEnd = input.selectionEnd
        val hasSelection = selectionStart >= 0 && selectionEnd >= 0
        val start = (if (hasSelection) minOf(selectionStart, selectionEnd) else editable.length)
            .coerceIn(0, editable.length)
        val end = (if (hasSelection) maxOf(selectionStart, selectionEnd) else editable.length)
            .coerceIn(0, editable.length)
        editable.replace(start, end, stamp)
        input.setSelection((start + stamp.length).coerceAtMost(editable.length))
    }

    // 历史底部“存档 / 读档”操作栏：竖屏在全屏历史浮层内，横屏在显示栏底部
    private fun installHistoryArchiveButtons() {
        binding.fullscreenHistoryArchiveBar?.let { bar ->
            bar.historyArchiveSaveButton.setOnClickListener { showHistoryArchiveSaveDialog() }
            bar.historyArchiveLoadButton.setOnClickListener { showHistoryArchiveLoadDialog() }
        }
        binding.historyArchiveBar?.let { bar ->
            bar.historyArchiveSaveButton.setOnClickListener { showHistoryArchiveSaveDialog() }
            bar.historyArchiveLoadButton.setOnClickListener { showHistoryArchiveLoadDialog() }
        }
        if (binding.fullscreenHistoryOverlay == null) {
            // 横屏：滑动到最早的历史记录（列表底部）时显示操作栏
            binding.historyRecylcleView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    updateLandscapeHistoryArchiveBar()
                }
            })
        }
    }

    private fun updateLandscapeHistoryArchiveBar() {
        val bar = binding.historyArchiveBar?.root ?: return
        binding.historyRecylcleView.post {
            val historyDisabled = MyPreferences(this).historySize!!.toInt() == 0
            val atEarliest = historyAdapter.itemCount > 0 &&
                !binding.historyRecylcleView.canScrollVertically(1)
            // 用 INVISIBLE 而不是 GONE：保持列表视口高度不变，避免显示/隐藏切换时滚动范围变化造成循环布局
            val target = if (atEarliest && !historyDisabled) View.VISIBLE else View.INVISIBLE
            if (bar.visibility != target) bar.visibility = target
        }
    }

    private fun showHistoryArchiveSaveDialog() {
        val dialogView = layoutInflater.inflate(R.layout.history_archive_save_dialog, null)
        val input = dialogView.findViewById<EditText>(R.id.history_archive_name_input)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.history_archive_save)
            .setView(dialogView)
            .setNeutralButton(R.string.history_archive_insert_datetime, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                insertDateTimeAtCursor(input)
            }
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text?.toString()?.trim().orEmpty()
                val prefs = MyPreferences(this)
                when {
                    name.isEmpty() -> {
                        input.error = getString(R.string.history_archive_name_empty_error)
                    }
                    prefs.getHistoryArchives().any { it.name == name } -> {
                        input.error = getString(R.string.history_archive_name_duplicate_error)
                    }
                    else -> {
                        prefs.saveHistoryArchive(
                            HistoryArchive(
                                name = name,
                                savedAt = System.currentTimeMillis(),
                                items = historyAdapter.snapshot().map { it.copy() }
                            )
                        )
                        Toast.makeText(
                            this,
                            getString(R.string.history_archive_saved_toast, name),
                            Toast.LENGTH_SHORT
                        ).show()
                        dialog.dismiss()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showHistoryArchiveLoadDialog() {
        val dialogView = layoutInflater.inflate(R.layout.history_archive_load_dialog, null)
        val scroll = dialogView.findViewById<MaxHeightScrollView>(R.id.history_archive_scroll)
        val container = dialogView.findViewById<LinearLayout>(R.id.history_archive_list_container)
        val emptyText = dialogView.findViewById<TextView>(R.id.history_archive_empty_text)
        scroll.maxHeight = (320f * resources.displayMetrics.density).toInt()

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.history_archive_load)
            .setView(dialogView)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        val archives = MyPreferences(this).getHistoryArchives()
        if (archives.isEmpty()) {
            scroll.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
        } else {
            scroll.visibility = View.VISIBLE
            emptyText.visibility = View.GONE
            val density = resources.displayMetrics.density
            val dividerColor = resolveThemeColor(R.attr.text_third_color, R.color.text_third_color)
            val dividerInset = (14f * density).toInt()
            archives.forEachIndexed { index, archive ->
                if (index > 0) {
                    // 相邻存档之间加细分隔线，与条目文字左边缘对齐
                    val divider = View(this).apply {
                        alpha = 0.3f
                        setBackgroundColor(dividerColor)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            (1f * density).toInt().coerceAtLeast(1)
                        ).apply {
                            marginStart = dividerInset
                            marginEnd = dividerInset
                        }
                    }
                    container.addView(divider)
                }
                val row = layoutInflater.inflate(
                    R.layout.history_archive_item,
                    container,
                    false
                ) as TextView
                row.text = archive.name
                row.setOnClickListener {
                    dialog.dismiss()
                    restoreHistoryArchive(archive)
                }
                container.addView(row)
            }
        }
        dialog.show()
    }

    private fun restoreHistoryArchive(archive: HistoryArchive) {
        val prefs = MyPreferences(this)
        prefs.replaceHistoryWithSnapshot(archive.items)
        lastLoadedHistoryRaw = prefs.historyRaw
        lastLoadedHistorySize = prefs.historySize
        historyAdapter.reloadHistory()
        checkEmptyHistoryForNoHistoryLabel()
        scrollHistoryToBottom()
        updateLandscapeHistoryArchiveBar()
        Toast.makeText(
            this,
            getString(R.string.history_archive_loaded_toast, archive.name),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showHistoryNoteActionBubble(anchor: View, noteElement: History, touchX: Float, touchY: Float) {
        dismissHistoryActionPopup()
        val content = layoutInflater.inflate(R.layout.history_note_action_popup, null)
        val density = resources.displayMetrics.density
        val popup = PopupWindow(
            content,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 12f * density
            animationStyle = 0
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setOnDismissListener {
                if (historyActionPopup === this) historyActionPopup = null
            }
        }

        content.findViewById<View>(R.id.history_note_action_edit).setOnClickListener {
            popup.dismiss()
            showHistoryNoteDialog(noteElement, editMode = true)
        }
        content.findViewById<View>(R.id.history_note_action_delete).setOnClickListener {
            popup.dismiss()
            deleteHistoryRowById(noteElement.id)
        }

        val maxWidth = (resources.displayMetrics.widthPixels - 16f * density).toInt()
        content.measure(
            View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        historyActionPopup = popup
        showClickOriginPopup(content, popup, anchor, touchX, touchY, density)
    }

    private fun updateHistoryNote(noteId: String, note: String) {
        val current = historyAdapter.snapshot().toMutableList()
        val index = current.indexOfFirst { it.id == noteId }
        if (index < 0) return
        current[index] = current[index].copy(note = note)
        MyPreferences(this).saveHistory(current)
        historyAdapter.reloadHistory()
    }

    private fun insertHistoryNoteAbove(historyElement: History, note: String) {
        val current = historyAdapter.snapshot().toMutableList()
        val index = current.indexOfFirst { it.id == historyElement.id }
        if (index < 0) return
        current.add(
            index,
            History(
                calculation = "",
                result = "",
                time = System.currentTimeMillis().toString(),
                id = UUID.randomUUID().toString(),
                type = History.TYPE_NOTE,
                note = note
            )
        )
        MyPreferences(this).saveHistory(current)
        historyAdapter.reloadHistory()
        checkEmptyHistoryForNoHistoryLabel()
        binding.historyRecylcleView.scrollToPosition(index)
        binding.fullscreenHistoryRecyclerView?.scrollToPosition(index)
    }

    private fun copyToClipboard(label: String, value: String) {
        val clipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.setPrimaryClip(ClipData.newPlainText(label, value))
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            Toast.makeText(this, R.string.value_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyHistoryRow(historyElement: History) {
        val text = "${historyElement.calculation} = ${historyElement.result}"
        copyToClipboard(getString(R.string.copied_history_row), text)
    }

    private fun copyAllHistory() {
        val lines = historyAdapter.snapshot().mapNotNull { item ->
            if (item.isNote) {
                item.note?.takeIf { it.isNotBlank() }
            } else {
                "${item.calculation} = ${item.result}"
            }
        }
        copyToClipboard(getString(R.string.copied_history_all), lines.joinToString("\n"))
    }

    private fun deleteHistoryRowById(historyId: String) {
        val current = historyAdapter.snapshot().toMutableList()
        val index = current.indexOfFirst { it.id == historyId }
        if (index < 0) return
        current.removeAt(index)
        MyPreferences(this).saveHistory(current)
        historyAdapter.reloadHistory()
        checkEmptyHistoryForNoHistoryLabel()
    }

    private fun parseHistoryResult(result: String): BigDecimal? {
        val normalized = result
            .replace(groupingSeparatorSymbol, "")
            .replace(decimalSeparatorSymbol, ".")
            .replace('−', '-')
            .trim()
        return normalized.toBigDecimalOrNull()
    }

    private fun collectHistoryValues(items: List<History>): List<BigDecimal> =
        items.asSequence()
            .filterNot { it.isNote }
            .mapNotNull { parseHistoryResult(it.result) }
            .toList()

    private fun computeSegmentValues(historyElement: History): List<BigDecimal> {
        val items = historyAdapter.snapshot()
        val selectedIndex = items.indexOfFirst { it.id == historyElement.id }
        if (selectedIndex < 0) return emptyList()

        var precedingNoteIndex = -1
        for (index in selectedIndex downTo 0) {
            if (items[index].isNote) {
                precedingNoteIndex = index
                break
            }
        }
        val segmentStart = if (precedingNoteIndex >= 0) precedingNoteIndex + 1 else 0
        var segmentEnd = items.size
        for (index in segmentStart until items.size) {
            if (items[index].isNote) {
                segmentEnd = index
                break
            }
        }
        return collectHistoryValues(items.subList(segmentStart, segmentEnd))
    }

    private fun computeAllHistoryValues(): List<BigDecimal> =
        collectHistoryValues(historyAdapter.snapshot())

    private fun formatHistoryValue(value: BigDecimal): String {
        val normalized = if (value.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO
        } else {
            value.stripTrailingZeros()
        }
        val plain = normalized.toPlainString().replace(".", decimalSeparatorSymbol)
        return formatNumberForDisplay(plain)
    }

    // 求和过程：把参与求和的各条结果按原顺序用 “ + ” 连接（负数加括号）
    private fun formatHistoryProcess(values: List<BigDecimal>): String {
        if (values.isEmpty()) return formatHistoryValue(BigDecimal.ZERO)
        return values.joinToString(" + ") { value ->
            val formatted = formatHistoryValue(value)
            if (formatted.startsWith("-")) "($formatted)" else formatted
        }
    }

    private fun showHistorySumResultBubble(
        anchor: View,
        title: String,
        values: List<BigDecimal>,
        sum: BigDecimal
    ) {
        dismissHistoryActionPopup()
        val content = layoutInflater.inflate(R.layout.history_sum_result_popup, null)
        content.findViewById<TextView>(R.id.history_sum_result_title).text = title
        val processView = content.findViewById<TextView>(R.id.history_sum_result_process)
        val processText = formatHistoryProcess(values)
        processView.text = processText
        val resultView = content.findViewById<TextView>(R.id.history_sum_result_value)
        val resultText = buildHistorySumResultText(sum)
        resultView.text = resultText

        val density = resources.displayMetrics.density
        val horizontalPadding = (28f * density).toInt()
        val minBubbleWidth = (240f * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val maxBubbleWidth = maxOf(
            minBubbleWidth,
            minOf((360f * density).toInt(), screenWidth - (32f * density).toInt())
        )
        val baseInnerWidth = minBubbleWidth - horizontalPadding
        // 量级与结果尽量同行：气泡至少容纳整行结果；过程较多时按两行所需宽度适当加宽（上限 360dp）
        val resultLineWidth = measureSingleLineTextWidth(resultText, resultView.paint) + horizontalPadding
        val processSingleLineWidth = measureSingleLineTextWidth(processText, processView.paint)
        var popupWidth = minBubbleWidth
        if (processSingleLineWidth > baseInnerWidth * 2) {
            val twoLineWidth = (processSingleLineWidth + 1) / 2 + horizontalPadding
            popupWidth = maxOf(popupWidth, minOf(twoLineWidth, maxBubbleWidth))
        }
        if (resultLineWidth > popupWidth) {
            popupWidth = minOf(resultLineWidth, maxBubbleWidth)
        }
        val maxPopupHeight = (resources.displayMetrics.heightPixels * 0.6f).toInt()
        // 以确定的气泡宽度测量，保证换行结果与最终显示一致
        content.measure(
            View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        var popupHeight = content.measuredHeight
        if (popupHeight > maxPopupHeight) {
            // 计算过程过长时限制气泡高度，内容在气泡内滚动，保证过程完整可读
            val scrollView = content.findViewById<ScrollView>(R.id.history_sum_result_scroll)
            val fixedHeight = popupHeight - scrollView.measuredHeight
            scrollView.layoutParams = scrollView.layoutParams.apply {
                height = (maxPopupHeight - fixedHeight).coerceAtLeast(0)
            }
            content.measure(
                View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxPopupHeight, View.MeasureSpec.AT_MOST)
            )
            popupHeight = content.measuredHeight.coerceAtMost(maxPopupHeight)
        }

        val popup = PopupWindow(
            content,
            popupWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 12f * density
            animationStyle = 0
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setOnDismissListener {
                if (historyActionPopup === this) historyActionPopup = null
            }
        }
        content.findViewById<View>(R.id.history_sum_result_close).setOnClickListener {
            popup.dismiss()
        }

        val anchorLocation = IntArray(2)
        anchor.getLocationOnScreen(anchorLocation)
        val spaceBelow = resources.displayMetrics.heightPixels -
            (anchorLocation[1] + anchor.height)
        val showAbove = spaceBelow < popupHeight + 16f * density
        val yOffset = if (showAbove) {
            -(popupHeight + 8f * density).toInt()
        } else {
            (8f * density).toInt()
        }

        historyActionPopup = popup
        popup.showAsDropDown(anchor, -(8f * density).toInt(), yOffset, Gravity.END)
    }

    // 求和结果文本：“= 数值 (量级)”，量级用较小字号与次要文字色紧跟结果同行显示
    private fun buildHistorySumResultText(sum: BigDecimal): CharSequence {
        val builder = SpannableStringBuilder("= ${formatHistoryValue(sum)}")
        val annotation = ResultAnnotation.annotationFor(sum) ?: return builder
        builder.append(" ")
        val annotationStart = builder.length
        builder.append(annotation)
        builder.setSpan(
            RelativeSizeSpan(0.7f),
            annotationStart,
            builder.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        builder.setSpan(
            ForegroundColorSpan(
                resolveThemeColor(R.attr.text_second_color, R.color.text_second_color)
            ),
            annotationStart,
            builder.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return builder
    }

    private fun measureSingleLineTextWidth(text: CharSequence, paint: android.text.TextPaint): Int {
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, 100000)
            .setIncludePad(false)
            .build()
        var maxWidth = 0f
        for (line in 0 until layout.lineCount) {
            maxWidth = maxOf(maxWidth, layout.getLineWidth(line))
        }
        return kotlin.math.ceil(maxWidth.toDouble()).toInt()
    }

    private fun clearAllHistoryFromBubble() {
        MyPreferences(this).saveHistory(mutableListOf())
        historyAdapter.clearHistory()
        checkEmptyHistoryForNoHistoryLabel()
        if (isHistoryExpansionVisible()) collapseHistoryExpansion()
    }

    private fun showHistoryActionBubble(anchor: View, historyElement: History, touchX: Float, touchY: Float) {
        dismissHistoryActionPopup()
        val content = layoutInflater.inflate(R.layout.history_action_popup, null)
        val density = resources.displayMetrics.density
        val popup = PopupWindow(
            content,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 12f * density
            animationStyle = 0
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setOnDismissListener {
                if (historyActionPopup === this) historyActionPopup = null
            }
        }

        val actionIds = listOf(
            R.id.history_action_insert_note,
            R.id.history_action_segment_sum,
            R.id.history_action_all_sum,
            R.id.history_action_copy_row,
            R.id.history_action_copy_all,
            R.id.history_action_delete_row,
            R.id.history_action_clear_all
        )
        actionIds.forEach { actionId ->
            content.findViewById<View>(actionId)?.setOnClickListener {
                handleHistoryAction(actionId, historyElement, anchor)
            }
        }

        val maxWidth = (resources.displayMetrics.widthPixels - 16f * density).toInt()
        content.measure(
            View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        historyActionPopup = popup
        showClickOriginPopup(content, popup, anchor, touchX, touchY, density)
    }

    private fun showClickOriginPopup(
        content: View,
        popup: PopupWindow,
        anchor: View,
        touchX: Float,
        touchY: Float,
        density: Float
    ) {
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val popupWidth = content.measuredWidth
        val popupHeight = content.measuredHeight
        val anchorLocation = IntArray(2)
        anchor.getLocationOnScreen(anchorLocation)
        val hasTouchPoint = touchX > 0f || touchY > 0f
        val resolvedTouchX = if (hasTouchPoint) touchX else anchorLocation[0] + anchor.width / 2f
        val resolvedTouchY = if (hasTouchPoint) touchY else anchorLocation[1] + anchor.height / 2f
        val margin = 8f * density
        val maxLeft = (screenWidth - popupWidth - margin).coerceAtLeast(margin)
        val desiredLeft = (resolvedTouchX - popupWidth / 2f).coerceIn(margin, maxLeft)
        val xOffset = (desiredLeft - anchorLocation[0]).toInt()
        val spaceBelow = screenHeight - (anchorLocation[1] + anchor.height)
        val showAbove = spaceBelow < popupHeight + 16f * density
        val yOffset = if (showAbove) {
            -(popupHeight + margin).toInt()
        } else {
            margin.toInt()
        }

        content.alpha = 0f
        content.scaleX = 0.18f
        content.scaleY = 0.18f
        popup.showAsDropDown(anchor, xOffset, yOffset, Gravity.NO_GRAVITY)
        content.post {
            val contentLocation = IntArray(2)
            content.getLocationOnScreen(contentLocation)
            content.pivotX = (resolvedTouchX - contentLocation[0])
                .coerceIn(0f, content.width.toFloat())
            content.pivotY = (resolvedTouchY - contentLocation[1])
                .coerceIn(0f, content.height.toFloat())
            content.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun historyCollapsedHeight(): Int =
        binding.historyRecylcleView.height.coerceAtLeast(1)

    private fun historyExpandedHeight(): Int {
        // 竖屏：浮层父容器是根布局（覆盖整屏）；横屏：浮层在显示栏内（只覆盖显示栏）。
        // 父容器带有状态栏/导航栏 padding 时需扣除，否则底部操作栏会被裁到屏幕外。
        val parent = binding.fullscreenHistoryOverlay?.parent as? View
        val parentHeight = parent?.let { it.height - it.paddingTop - it.paddingBottom } ?: 0
        return parentHeight.takeIf { it > 0 }
            ?: binding.mainConstraintLayout.height.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels
    }

    private fun setHistoryExpansionHeight(height: Int) {
        val overlay = binding.fullscreenHistoryOverlay ?: return
        val clampedHeight = height.coerceIn(0, historyExpandedHeight())
        val params = overlay.layoutParams
        if (params.height != clampedHeight) {
            params.height = clampedHeight
            overlay.layoutParams = params
        }
        if (clampedHeight > 0) {
            if (overlay.visibility != View.VISIBLE) overlay.visibility = View.VISIBLE
            binding.fullscreenHistoryRecyclerView?.visibility = View.VISIBLE
            binding.fullscreenNoHistoryText?.visibility = View.GONE
        } else {
            overlay.visibility = View.GONE
        }
        // 竖屏全屏历史完全展开时才显示底部“存档 / 读档”操作栏
        val fullyExpanded = clampedHeight > 0 && clampedHeight >= historyExpandedHeight()
        binding.fullscreenHistoryArchiveBar?.root?.visibility =
            if (fullyExpanded) View.VISIBLE else View.GONE
    }

    private fun beginHistoryExpansion(initialHeight: Int) {
        dismissHistoryActionPopup()
        val overlay = binding.fullscreenHistoryOverlay ?: return
        binding.fullscreenHistoryRecyclerView?.visibility = View.VISIBLE
        binding.fullscreenNoHistoryText?.visibility = View.GONE
        overlay.visibility = View.VISIBLE
        setHistoryExpansionHeight(initialHeight)
        scrollHistoryToBottom()
    }

    private fun animateHistoryExpansion(targetHeight: Int) {
        val overlay = binding.fullscreenHistoryOverlay ?: return
        val previousAnimator = historyExpansionAnimator
        historyExpansionAnimator = null
        previousAnimator?.cancel()
        val startHeight = overlay.height
        if (startHeight == targetHeight) {
            setHistoryExpansionHeight(targetHeight)
            if (targetHeight > 0) scrollHistoryToBottom()
            return
        }
        val totalHeight = historyExpandedHeight().coerceAtLeast(1)
        val duration = (280f * abs(targetHeight - startHeight) / totalHeight)
            .toInt()
            .coerceIn(120, 280)
        val animator = ValueAnimator.ofInt(startHeight, targetHeight).apply {
            this.duration = duration.toLong()
            interpolator = if (targetHeight > startHeight) {
                DecelerateInterpolator()
            } else {
                AccelerateInterpolator()
            }
            addUpdateListener { animation ->
                setHistoryExpansionHeight(animation.animatedValue as Int)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (historyExpansionAnimator !== animation) return
                    historyExpansionAnimator = null
                    setHistoryExpansionHeight(targetHeight)
                    if (targetHeight > 0) scrollHistoryToBottom()
                }
            })
        }
        historyExpansionAnimator = animator
        animator.start()
    }

    private fun settleHistoryExpansion(currentHeight: Int, velocityY: Float, expandingGesture: Boolean) {
        val expandedHeight = historyExpandedHeight()
        val baseHeight = historyCollapsedHeight()
        val range = (expandedHeight - baseHeight).coerceAtLeast(1)
        val targetHeight = if (expandingGesture) {
            val shouldExpand = currentHeight >= baseHeight + range * 0.28f || velocityY > 700f
            if (shouldExpand) expandedHeight else 0
        } else {
            val shouldCollapse = currentHeight <= expandedHeight - range * 0.28f || velocityY < -700f
            if (shouldCollapse) 0 else expandedHeight
        }
        animateHistoryExpansion(targetHeight)
    }

    private fun collapseHistoryExpansion() {
        dismissHistoryActionPopup()
        if (!isHistoryExpansionVisible()) return
        animateHistoryExpansion(0)
    }

    private fun isHistoryExpansionVisible(): Boolean {
        val overlay = binding.fullscreenHistoryOverlay ?: return false
        return overlay.visibility == View.VISIBLE && overlay.height > 0
    }

    private fun installHistoryPullGesture() {
        // 横屏布局不提供全屏历史浮层，也就不安装下拉展开手势
        if (binding.fullscreenHistoryOverlay == null) return
        val recyclerView = binding.historyRecylcleView
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startY = 0f
        var startHeight = 0
        var tracking = false
        var dragging = false
        var previousY = 0f
        var previousTime = 0L
        var velocityY = 0f

        recyclerView.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startY = event.rawY
                        previousY = event.rawY
                        previousTime = event.eventTime
                        velocityY = 0f
                        tracking = historyAdapter.itemCount > 0 && !rv.canScrollVertically(-1)
                        dragging = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (tracking) {
                            val deltaY = event.rawY - startY
                            if (deltaY > touchSlop) {
                                dragging = true
                                startHeight = historyCollapsedHeight()
                                beginHistoryExpansion((startHeight + deltaY).toInt())
                                return true
                            } else if (deltaY < -touchSlop) {
                                tracking = false
                            }
                        }
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        tracking = false
                        dragging = false
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, event: MotionEvent) {
                if (!dragging) return
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val dt = event.eventTime - previousTime
                        if (dt > 0) {
                            velocityY = (event.rawY - previousY) / dt * 1000f
                        }
                        previousY = event.rawY
                        previousTime = event.eventTime
                        setHistoryExpansionHeight((startHeight + event.rawY - startY).toInt())
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        dragging = false
                        tracking = false
                        settleHistoryExpansion(
                            binding.fullscreenHistoryOverlay?.height ?: 0,
                            velocityY,
                            expandingGesture = true
                        )
                    }
                }
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        })
    }

    private fun installFullscreenHistoryDismissGesture() {
        val recyclerView = binding.fullscreenHistoryRecyclerView ?: return
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startY = 0f
        var startHeight = 0
        var tracking = false
        var dragging = false
        var previousY = 0f
        var previousTime = 0L
        var velocityY = 0f

        recyclerView.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startY = event.rawY
                        previousY = event.rawY
                        previousTime = event.eventTime
                        velocityY = 0f
                        val overlay = binding.fullscreenHistoryOverlay
                        tracking = overlay?.visibility == View.VISIBLE &&
                            !rv.canScrollVertically(1)
                        dragging = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (tracking) {
                            val deltaY = event.rawY - startY
                            if (deltaY < -touchSlop) {
                                dragging = true
                                startHeight = binding.fullscreenHistoryOverlay?.height ?: 0
                                return true
                            } else if (deltaY > touchSlop) {
                                tracking = false
                            }
                        }
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        tracking = false
                        dragging = false
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, event: MotionEvent) {
                if (!dragging) return
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val dt = event.eventTime - previousTime
                        if (dt > 0) {
                            velocityY = (event.rawY - previousY) / dt * 1000f
                        }
                        previousY = event.rawY
                        previousTime = event.eventTime
                        setHistoryExpansionHeight((startHeight + event.rawY - startY).toInt())
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        dragging = false
                        tracking = false
                        settleHistoryExpansion(
                            binding.fullscreenHistoryOverlay?.height ?: 0,
                            velocityY,
                            expandingGesture = false
                        )
                    }
                }
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        })
    }

    private fun scrollHistoryToBottom() {
        val lastPosition = historyAdapter.itemCount - 1
        if (lastPosition < 0) return
        binding.historyRecylcleView.scrollToPosition(lastPosition)
        binding.fullscreenHistoryRecyclerView?.scrollToPosition(lastPosition)
        updateLandscapeHistoryArchiveBar()
    }

    private fun deleteElementFromHistory(position: Int) {
        lifecycleScope.launch(Dispatchers.Default) {
            val history = MyPreferences(this@MainActivity).getHistory()
            history.removeAt(position)
            MyPreferences(this@MainActivity).saveHistory(history)
        }
    }

    fun openSettings(view: View) {
        // 点击瞬间给出触觉与缩放反馈，避免设置页加载期间没有响应感
        keyVibration(view)
        view.animate().cancel()
        view.animate()
            .scaleX(0.88f)
            .scaleY(0.88f)
            .setDuration(60L)
            .withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
            }
            .start()
        startActivity(Intent(this, SettingsActivity::class.java))
        overridePendingTransition(0, 0)
    }


    private fun keyVibration(view: View) {
        if (MyPreferences(this).vibrationMode) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
        }
    }

    private fun updateVoiceFabState() {
        val enabled = MyPreferences(this).voiceEnabled
        binding.voiceFab?.apply {
            alpha = 1f
            setImageResource(if (enabled) R.drawable.ic_fab_voice else R.drawable.ic_fab_voice_off)
        }
    }

    private fun toggleVoiceFromFab() {
        val preferences = MyPreferences(this)
        preferences.voiceEnabled = !preferences.voiceEnabled
        if (!preferences.voiceEnabled) {
            stopVoice()
        }
        updateVoiceFabState()
    }
    private fun getVoiceSpeaker(): LocalVoiceSpeaker =
        voiceSpeaker ?: LocalVoiceSpeaker(this).also { voiceSpeaker = it }

    /** 播报片段序列（按键、结果、错误、清空共用）；语音总开关关闭时静默忽略。 */
    private fun speak(tokens: List<Int>) {
        if (tokens.isEmpty()) return
        val prefs = MyPreferences(this)
        if (!prefs.voiceEnabled) return
        getVoiceSpeaker().speak(tokens, prefs.voiceSpeechRatePreset)
    }

    /** 按键报数：按下数字键/小数点时读出该字符；需同时开启语音与按键报数。 */
    private fun speakKey(key: String) {
        val prefs = MyPreferences(this)
        if (!prefs.voiceEnabled || !prefs.voiceKeyPress) return
        val tokens = NumberSpeaker.tokensForDigitKey(key)
        if (tokens.isNotEmpty()) getVoiceSpeaker().speak(tokens, prefs.voiceSpeechRatePreset)
    }

    private fun stopVoice() {
        voiceSpeaker?.stop()
    }

    /** 运算符按键播报：加/减/乘/除以/次方/平方/百分号/阶乘/根号；仅受语音总开关控制。 */
    private fun speakOperator(key: String) {
        val prefs = MyPreferences(this)
        if (!prefs.voiceEnabled) return
        val tokens = NumberSpeaker.tokensForOperatorKey(key)
        if (tokens.isNotEmpty()) getVoiceSpeaker().speak(tokens, prefs.voiceSpeechRatePreset)
    }

    /** 结果播报：等于 + 计算结果（含小数/负数/科学计数法）。 */
    private fun speakResult() {
        val tokens = ArrayList<Int>()
        tokens.addAll(NumberSpeaker.PHRASE_EQUALS)
        tokens.addAll(NumberSpeaker.tokensForNumber(calculationResult.toString()))
        speak(tokens)
    }

    private fun setErrorColor(errorStatus: Boolean) {
        // Only run if the color needs to be updated
        runOnUiThread {
            if (errorStatus != errorStatusOld) {
                val inline = binding.inlineInput
                // Set error color
                if (errorStatus) {
                    inputField.setTextColor(
                        ContextCompat.getColor(
                            this,
                            R.color.calculation_error_color
                        )
                    )
                    inline.resultColor = ContextCompat.getColor(this, R.color.calculation_error_color)
                }
                // Clear error color
                else {
                    inputField.setTextColor(ContextCompat.getColor(this, R.color.text_color))
                    inline.resultColor = ContextCompat.getColor(this, R.color.text_second_color)
                }
                errorStatusOld = errorStatus
            }
        }
    }

    /** 设置实时结果显示；备注只参与显示，纯结果保存在 resultText 中供复制与历史使用。 */
    private fun applyResultText(
        text: CharSequence,
        showEquals: Boolean = true,
        annotation: String = ""
    ) {
        pureResultText = text
        val inline = binding.inlineInput
        inline.showEqualsSign = showEquals
        inline.resultAnnotation = annotation
        inline.resultText = text
        scrollDisplayToBottom()
    }

    private fun currentResultText(): CharSequence {
        val inline = binding.inlineInput
        return inline?.resultText ?: pureResultText
    }

    /** 多行显示时保持滚动到底部（最新输入/结果可见）。 */
    private fun scrollDisplayToBottom() {
        binding.displayScrollView?.post { binding.displayScrollView?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun updateDisplay(view: View, value: String) {
        val valueNoSeparators = value.replace(groupingSeparatorSymbol, "")
        val isValueInt = valueNoSeparators.toIntOrNull() != null

        // Reset input with current number if following "equal"
        if (isEqualLastAction) {
            if (isValueInt || value == decimalSeparatorSymbol) {
                inputField.setText("")
            } else {
                inputField.setSelection(inputField.text.length)
                scrollDisplayToBottom()
            }
            isEqualLastAction = false
        }

        if (!inputField.isCursorVisible) {
            inputField.isCursorVisible = true
        }

        lifecycleScope.launch(Dispatchers.Default) {
            withContext(Dispatchers.Main) {
                // Vibrate when key pressed
                keyVibration(view)
            }

            val formerValue = inputField.text.toString()
            val cursorPosition = inputField.selectionStart
            val leftValue = formerValue.subSequence(0, cursorPosition).toString()
            val leftValueFormatted =
                formatNumberForDisplay(leftValue)
            val rightValue = formerValue.subSequence(cursorPosition, formerValue.length).toString()

            val newValue = leftValue + value + rightValue

            val newValueFormatted =
                formatNumberForDisplay(newValue)

            withContext(Dispatchers.Main) {
                // Update Display
                inputField.setText(newValueFormatted)

                // Set cursor position
                if (isValueInt) {
                    val cursorOffset = newValueFormatted.length - newValue.length
                    inputField.setSelection(cursorPosition + value.length + cursorOffset)
                } else {
                    val desiredCursorPosition = leftValueFormatted.length + value.length
                    // Limit the cursor position to the length of the input
                    val safeCursorPosition = desiredCursorPosition.coerceAtMost(inputField.text.length)
                    inputField.setSelection(safeCursorPosition)
                }
            }
        }
    }

    private fun formatNumberForDisplay(text: String): String = NumberFormatter.format(
        text,
        decimalSeparatorSymbol,
        groupingSeparatorSymbol,
        MyPreferences(this).digitGroupingEnabled
    )

    private fun normalizeStoredResultForDisplay(result: String): String =
        formatNumberForDisplay(result.replace(groupingSeparatorSymbol, ""))

    private fun pushHistoryResultToCalculation(result: String) {
        val value = normalizeStoredResultForDisplay(result)
        val currentText = inputField.text?.toString().orEmpty()
        val selectionStart = inputField.selectionStart
            .takeIf { it >= 0 }
            ?.coerceIn(0, currentText.length)
            ?: currentText.length
        val selectionEnd = inputField.selectionEnd
            .takeIf { it >= selectionStart }
            ?.coerceIn(selectionStart, currentText.length)
            ?: selectionStart
        val rawNewText = currentText.substring(0, selectionStart) +
            value +
            currentText.substring(selectionEnd)
        val formattedText = formatNumberForDisplay(rawNewText)
        val formattedPrefix = formatNumberForDisplay(
            rawNewText.substring(0, selectionStart + value.length)
        )
        inputField.setText(formattedText)
        inputField.setSelection(formattedPrefix.length.coerceIn(0, formattedText.length))
        isEqualLastAction = false
    }
    private fun trimTrailingOperators(expression: String): String {
        var end = expression.length
        while (end > 0 && expression[end - 1] in "+-−×÷*/^#") {
            end--
        }
        return expression.substring(0, end)
    }
    private fun roundResult(result: BigDecimal): BigDecimal {
        val numberPrecision = MyPreferences(this).numberPrecision!!.toInt()
        var newResult = result.setScale(numberPrecision, RoundingMode.HALF_EVEN)
        if (MyPreferences(this).numberIntoScientificNotation && (newResult >= BigDecimal(9999) || newResult <= BigDecimal(
                0.1
            ))
        ) {
            val scientificString = String.format(Locale.US, "%.4g", result)
            newResult = BigDecimal(scientificString)
        }

        // Fix how is displayed 0 with BigDecimal
        val tempResult = newResult.toString().replace("E-", "").replace("E", "")
        val allCharsEqualToZero = tempResult.all { it == '0' }
        if (
            allCharsEqualToZero
            || newResult.toString().startsWith("0E")
        ) {
            return BigDecimal.ZERO
        }

        return newResult
    }

    private fun enableOrDisableScientistMode() {
        if (binding.scientistModeRow2.visibility != View.VISIBLE) {
            binding.scientistModeRow2.visibility = View.VISIBLE
            binding.scientistModeRow3.visibility = View.VISIBLE
            binding.scientistModeSwitchButton?.setImageResource(R.drawable.ic_baseline_keyboard_arrow_up_24)
            binding.degreeTextView.visibility = View.VISIBLE
            if (isDegreeModeActivated) {
                binding.degreeButton.text = getString(R.string.radian)
                binding.degreeTextView.text = getString(R.string.degree)
            }
            else {
                binding.degreeButton.text = getString(R.string.degree)
                binding.degreeTextView.text = getString(R.string.radian)
            }
        } else {
            // 收起为普通运算模式：连同 row1（开根号/π/平方/阶乘/展开按钮）一起隐藏
            binding.scientistModeRow1?.visibility = View.GONE
            binding.scientistModeRow2.visibility = View.GONE
            binding.scientistModeRow3.visibility = View.GONE
            binding.degreeTextView.visibility = View.GONE
        }
    }

    // Switch between degree and radian mode
    private fun toggleDegreeMode() {
        isDegreeModeActivated = !isDegreeModeActivated
        if (isDegreeModeActivated) {
            binding.degreeButton.text = getString(R.string.radian)
            binding.degreeTextView.text = getString(R.string.degree)
        }
        else {
            binding.degreeButton.text = getString(R.string.degree)
            binding.degreeTextView.text = getString(R.string.radian)
        }

        // Flip the variable afterwards
        //isDegreeModeActivated = !isDegreeModeActivated
    }

    @SuppressLint("SetTextI18n")
    private fun updateResultDisplay() {
        lifecycleScope.launch(Dispatchers.Default) {
            // Reset text color
            setErrorColor(false)

            val calculation = inputField.text.toString()

            if (calculation != "") {
                division_by_0 = false
                domain_error = false
                syntax_error = false
                is_infinity = false
                require_real_number = false

                val calculationTmp = Expression().getCleanExpression(
                    inputField.text.toString(),
                    decimalSeparatorSymbol,
                    groupingSeparatorSymbol
                )
                calculationResult =
                    Calculator(MyPreferences(this@MainActivity).numberPrecision!!.toInt()).evaluate(
                        calculationTmp,
                        isDegreeModeActivated
                    )

                // If result is a number and it is finite
                if (!(division_by_0 || domain_error || syntax_error || is_infinity || require_real_number)) {

                    // Round
                    calculationResult = roundResult(calculationResult)
                    var formattedResult = formatNumberForDisplay(
                        calculationResult.toString().replace(".", decimalSeparatorSymbol)
                    )

                    // Remove zeros at the end of the results (after point)
                    if (!MyPreferences(this@MainActivity).numberIntoScientificNotation || !(calculationResult >= BigDecimal(
                            9999
                        ) || calculationResult <= BigDecimal(0.1))
                    ) {
                        val resultSplited = calculationResult.toString().split('.')
                        if (resultSplited.size > 1) {
                            val resultPartAfterDecimalSeparator = resultSplited[1].trimEnd('0')
                            var resultWithoutZeros = resultSplited[0]
                            if (resultPartAfterDecimalSeparator != "") {
                                resultWithoutZeros =
                                    resultSplited[0] + "." + resultPartAfterDecimalSeparator
                            }
                            formattedResult = formatNumberForDisplay(
                                resultWithoutZeros.replace(".", decimalSeparatorSymbol)
                            )
                        }
                    }

                    withContext(Dispatchers.Main) {
                        if (formattedResult != calculation) {
                            // 实时计算区不显示量级备注；历史记录仍独立显示量级。
                            applyResultText(formattedResult, true)
                        } else {
                            applyResultText("", false)
                        }
                    }

                    // 实时计算区只做预览，不写入历史记录；历史仅在按下等号时记录。

                } else withContext(Dispatchers.Main) {
                    if (is_infinity && !division_by_0 && !domain_error && !require_real_number) {
                        if (calculationResult < BigDecimal.ZERO) applyResultText("-" + getString(R.string.infinity), false)
                        else applyResultText(getString(R.string.value_too_large), false)
                    } else {
                        applyResultText("")
                    }
                }
            } else {
                withContext(Dispatchers.Main) {
                    applyResultText("")
                }
            }
        }
    }

    fun keyDigitPadMappingToDisplay(view: View) {
        val key = (view as Button).text.toString()
        updateDisplay(view, key)
        speakKey(key)
    }

    @SuppressLint("SetTextI18n")
    private fun addSymbol(view: View, currentSymbol: String) {
        // Get input text length
        val textLength = inputField.text.length

        // If the input is not empty
        if (textLength > 0) {
            // Get cursor's current position
            val cursorPosition = inputField.selectionStart

            // Get next / previous characters relative to the cursor
            val nextChar =
                if (textLength - cursorPosition > 0) inputField.text[cursorPosition].toString() else "0" // use "0" as default like it's not a symbol
            val previousChar =
                if (cursorPosition > 0) inputField.text[cursorPosition - 1].toString() else "0"
            val prevSymbol =
                if (cursorPosition > 1) inputField.text[cursorPosition - 2].toString() else "0"

            if (currentSymbol != previousChar // Ignore multiple presses of the same button
                && currentSymbol != nextChar
                && previousChar != "√" // No symbol can be added on an empty square root
                && previousChar != decimalSeparatorSymbol // Ensure that the previous character is not a comma
                && (previousChar != "(" // Ensure that we are not at the beginning of a parenthesis
                        || currentSymbol == "-")
                && (prevSymbol !in "+\\-÷×" || previousChar !in "+\\-÷×")
            ) { // Minus symbol is an override
                // If previous character is a symbol, replace it
                if (previousChar.matches("[+\\-÷×^]".toRegex())) {
                    keyVibration(view)
                    speakOperator(currentSymbol)

                    val leftString = inputField.text.subSequence(0, cursorPosition - 1).toString()
                    val rightString = inputField.text.subSequence(cursorPosition, textLength).toString()

                    // Add a parenthesis if there is another symbol before minus
                    if (currentSymbol == "-") {
                        if (previousChar in "+-") {
                            inputField.setText(leftString + currentSymbol + rightString)
                            inputField.setSelection(cursorPosition)
                        } else {
                            inputField.setText(leftString + previousChar + currentSymbol + rightString)
                            inputField.setSelection(cursorPosition + 1)
                        }
                    } else if (cursorPosition > 1 && inputField.text[cursorPosition - 2] != '(') {
                        inputField.setText(leftString + currentSymbol + rightString)
                        inputField.setSelection(cursorPosition)
                    } else if (currentSymbol == "+") {
                        inputField.setText(leftString + rightString)
                        inputField.setSelection(cursorPosition - 1)
                    }
                }
                // If next character is a symbol, replace it
                else if (nextChar.matches("[+\\-÷×^%!]".toRegex())
                    && currentSymbol != "%"
                ) { // Make sure that percent symbol doesn't replace succeeding symbols
                    keyVibration(view)
                    speakOperator(currentSymbol)

                    val leftString = inputField.text.subSequence(0, cursorPosition).toString()
                    val rightString = inputField.text.subSequence(cursorPosition + 1, textLength).toString()

                    if (cursorPosition > 0 && previousChar != "(") {
                        inputField.setText(leftString + currentSymbol + rightString)
                        inputField.setSelection(cursorPosition + 1)
                    } else if (currentSymbol == "+") inputField.setText(leftString + rightString)
                }
                // Otherwise just update the display
                else if (cursorPosition > 0 || nextChar != "0" && currentSymbol == "-") {
                    updateDisplay(view, currentSymbol)
                    speakOperator(currentSymbol)
                } else keyVibration(view)
            } else keyVibration(view)
        } else { // Allow minus symbol, even if the input is empty
            if (currentSymbol == "-") {
                updateDisplay(view, currentSymbol)
                speakOperator(currentSymbol)
            }
            else keyVibration(view)
        }
    }

    fun addButton(view: View) {
        addSymbol(view, "+")
    }

    fun subtractButton(view: View) {
        addSymbol(view, "-")
    }

    fun divideButton(view: View) {
        addSymbol(view, "÷")
    }

    fun multiplyButton(view: View) {
        addSymbol(view, "×")
    }

    fun exponentButton(view: View) {
        addSymbol(view, "^")
    }

    fun pointButton(view: View) {
        val cursorPosition = inputField.selectionStart
        var currentNumber = ""
        if (inputField.text.toString().isNotEmpty()) {
            var startPosition = 0
            var endPosition = 0
            if (cursorPosition > 0) {
                startPosition = cursorPosition
                while (startPosition > 0 && (inputField.text[startPosition - 1].isDigit()
                            || inputField.text[startPosition - 1].toString() == decimalSeparatorSymbol
                            || inputField.text[startPosition - 1].toString() == groupingSeparatorSymbol)) {
                    startPosition -= 1
                }
            }
            if (cursorPosition == inputField.text.length) {
                endPosition = inputField.text.length
            }
            if (cursorPosition < inputField.text.length) {
                endPosition = if (cursorPosition != 0) cursorPosition else 0
                while (endPosition < inputField.text.length
                    && (inputField.text[endPosition].isDigit()
                            || inputField.text[endPosition].toString() == decimalSeparatorSymbol
                            || inputField.text[endPosition].toString() == groupingSeparatorSymbol)) {
                        endPosition += 1
                    }
            }
            currentNumber = inputField.text.substring(startPosition, endPosition)
        }
        if (decimalSeparatorSymbol !in currentNumber) {
            updateDisplay(view, decimalSeparatorSymbol)
            // 小数点按键报“点”（与系统区域设置的小数分隔符无关）
            speakKey(".")
        }
    }

    fun sineButton(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "sin(")
        } else {
            updateDisplay(view, "sin⁻¹(")
        }
    }

    fun cosineButton(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "cos(")
        } else {
            updateDisplay(view, "cos⁻¹(")
        }
    }

    fun tangentButton(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "tan(")
        } else {
            updateDisplay(view, "tan⁻¹(")
        }
    }

    fun eButton(view: View) {
        updateDisplay(view, "e")
    }

    fun naturalLogarithmButton(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "ln(")
        } else {
            updateDisplay(view, "exp(")
        }
    }

    fun logarithmButton(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "log(")
        } else {
            updateDisplay(view, "10^")
        }
    }

    fun log2Button(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "log₂(")
        } else {
            updateDisplay(view, "2^")
        }
    }

    fun piButton(view: View) {
        updateDisplay(view, "π")
    }

    fun factorialButton(view: View) {
        addSymbol(view, "!")
    }

    fun squareButton(view: View) {
        if (!isInvButtonClicked) {
            updateDisplay(view, "√")
            speakOperator("√")
        } else {
            if (MyPreferences(this).addModuloButton) {
                updateDisplay(view, "#")
            } else {
                updateDisplay(view, "^2")
                speakOperator("^2")
            }

        }
    }

    fun percent(view: View) {
        addSymbol(view, "%")
    }

    @SuppressLint("SetTextI18n")
    fun degreeButton(view: View) {
        keyVibration(view)
        toggleDegreeMode()
        updateResultDisplay()
    }

    fun invButton(view: View) {
        keyVibration(view)

        if (!isInvButtonClicked) {
            isInvButtonClicked = true

            // change buttons
            binding.sineButton.setText(R.string.sineInv)
            binding.cosineButton.setText(R.string.cosineInv)
            binding.tangentButton.setText(R.string.tangentInv)
            binding.naturalLogarithmButton.setText(R.string.naturalLogarithmInv)
            binding.logarithmButton.setText(R.string.logarithmInv)
            binding.log2Button?.setText(R.string.logtwoInv)
            if (MyPreferences(this).addModuloButton) {
                binding.squareButton.setText(R.string.squareInvModuloVersion)
            } else {
                binding.squareButton.setText(R.string.squareInv)
            }

        } else {
            isInvButtonClicked = false

            // change buttons
            binding.sineButton.setText(R.string.sine)
            binding.cosineButton.setText(R.string.cosine)
            binding.tangentButton.setText(R.string.tangent)
            binding.naturalLogarithmButton.setText(R.string.naturalLogarithm)
            binding.logarithmButton.setText(R.string.logarithm)
            binding.log2Button?.setText(R.string.logtwo)
            binding.squareButton.setText(R.string.square)
        }
    }

    fun clearButton(view: View) {
        keyVibration(view)
        val hadContent = inputField.text.isNotEmpty() || currentResultText().isNotEmpty()
        inputField.setText("")
        applyResultText("")
        // 清空（AC）操作播报“归零”；若本来为空则仅打断正在进行的播报
        if (hadContent) speak(NumberSpeaker.PHRASE_CLEAR) else stopVoice()
    }

    @SuppressLint("SetTextI18n")
    fun equalsButton(view: View) {
        lifecycleScope.launch(Dispatchers.Default) {
            keyVibration(view)

            val rawCalculation = inputField.text.toString()
            val calculation = trimTrailingOperators(rawCalculation)

            if (rawCalculation.isNotEmpty() && calculation.isEmpty()) {
                withContext(Dispatchers.Main) {
                    setErrorColor(true)
                    applyResultText(getString(R.string.syntax_error), false)
                    speak(NumberSpeaker.PHRASE_SYNTAX_ERROR)
                }
                return@launch
            }

            if (calculation != "") {
                division_by_0 = false
                domain_error = false
                syntax_error = false
                is_infinity = false
                require_real_number = false
                val calculationTmp = Expression().getCleanExpression(
                    calculation,
                    decimalSeparatorSymbol,
                    groupingSeparatorSymbol
                )
                calculationResult = Calculator(
                    MyPreferences(this@MainActivity).numberPrecision!!.toInt()
                ).evaluate(calculationTmp, isDegreeModeActivated)
                calculationResult = roundResult(calculationResult)

                val resultString = calculationResult.toString()
                var formattedResult = formatNumberForDisplay(
                    resultString.replace(".", decimalSeparatorSymbol)
                )

                // If result is a number and it is finite
                if (!(division_by_0 || domain_error || syntax_error || is_infinity || require_real_number)) {

                    // Remove zeros at the end of the results (after point)
                    val resultSplited = resultString.split('.')
                    if (resultSplited.size > 1) {
                        val resultPartAfterDecimalSeparator = resultSplited[1].trimEnd('0')
                        var resultWithoutZeros = resultSplited[0]
                        if (resultPartAfterDecimalSeparator != "") {
                            resultWithoutZeros =
                                resultSplited[0] + "." + resultPartAfterDecimalSeparator
                        }
                        formattedResult = formatNumberForDisplay(
                            resultWithoutZeros.replace(".", decimalSeparatorSymbol)
                        )
                    }

                    // Hide the cursor before updating inputField to avoid weird cursor movement
                    withContext(Dispatchers.Main) {
                        inputField.isCursorVisible = false
                    }

                    // Display result
                    withContext(Dispatchers.Main) { inputField.setText(formattedResult) }

                    // Set cursor
                    withContext(Dispatchers.Main) {
                        // Scroll to the end
                        inputField.setSelection(inputField.length())

                        // Hide the cursor (do not remove this, it's not a duplicate)
                        inputField.isCursorVisible = false

                        // 实时计算区结果不追加量级备注。
                        applyResultText("", false)

                        // 结果播报：等于 + 结果
                        speakResult()
                    }

                    // 按下等号即视为运算完成：无论算式与结果是否相同、是否与上一条历史相同，都记录到历史
                    val history = MyPreferences(this@MainActivity).getHistory()

                    // Store time
                    val currentTime = System.currentTimeMillis().toString()

                    // Save to history
                    val historyElementId = UUID.randomUUID().toString()
                    history.add(
                        History(
                            calculation = calculation,
                            result = formattedResult,
                            time = currentTime,
                            id = historyElementId // Generate a random id
                        )
                    )

                    MyPreferences(this@MainActivity).saveHistory(history)

                    // Update history variables in the UI
                    withContext(Dispatchers.Main) {
                        historyAdapter.appendOneHistoryElement(
                            History(
                                calculation = calculation,
                                result = formattedResult,
                                time = currentTime,
                                id = historyElementId
                            )
                        )

                        // Remove former results if > historySize preference
                        val historySize = MyPreferences(this@MainActivity).historySize!!.toInt()
                        while (historySize != -1 && historyAdapter.itemCount >= historySize && historyAdapter.itemCount > 0) {
                            historyAdapter.removeFirstHistoryElement()
                        }
                        checkEmptyHistoryForNoHistoryLabel()
                        // Scroll to the bottom of the recycle view
                        scrollHistoryToBottom()
                    }
                    isEqualLastAction = true
                } else {
                    withContext(Dispatchers.Main) {
                        if (syntax_error) {
                            setErrorColor(true)
                            applyResultText(getString(R.string.syntax_error), false)
                            speak(NumberSpeaker.PHRASE_SYNTAX_ERROR)
                        } else if (domain_error) {
                            setErrorColor(true)
                            applyResultText(getString(R.string.domain_error), false)
                            speak(NumberSpeaker.PHRASE_DOMAIN_ERROR)
                        } else if (require_real_number) {
                            setErrorColor(true)
                            applyResultText(getString(R.string.require_real_number), false)
                            speak(NumberSpeaker.PHRASE_INVALID_RESULT)
                        } else if (division_by_0) {
                            setErrorColor(true)
                            applyResultText(getString(R.string.division_by_0), false)
                            speak(NumberSpeaker.PHRASE_DIVIDE_BY_ZERO)
                        } else if (is_infinity) {
                            if (calculationResult < BigDecimal.ZERO) applyResultText("-" + getString(
                                R.string.infinity
                            ), false)
                            else applyResultText(getString(R.string.value_too_large), false)
                            speak(NumberSpeaker.PHRASE_OUT_OF_RANGE)
                            //} else if (result.isNaN()) {
                            //    setErrorColor(true)
                            //    binding.resultDisplay.setText(getString(R.string.math_error))
                        } else {
                            applyResultText(formattedResult, true)
                            isEqualLastAction =
                                true // Do not clear the calculation (if you click into a number) if there is an error
                        }
                    }
                }

            } else {
                withContext(Dispatchers.Main) { applyResultText("") }
            }
        }
    }

    fun leftParenthesisButton(view: View) {
        updateDisplay(view, "(")
        speakOperator("(")
    }

    fun rightParenthesisButton(view: View) {
        updateDisplay(view, ")")
        speakOperator(")")
    }

    fun parenthesesButton(view: View) {
        val cursorPosition = inputField.selectionStart
        val textLength = inputField.text.length

        var openParentheses = 0
        var closeParentheses = 0

        val text = inputField.text.toString()

        for (i in 0 until cursorPosition) {
            if (text[i] == '(') {
                openParentheses += 1
            }
            if (text[i] == ')') {
                closeParentheses += 1
            }
        }

        if (
            !(textLength > cursorPosition && inputField.text.toString()[cursorPosition] in "×÷+-^")
            && (
                    openParentheses == closeParentheses
                            || inputField.text.toString()[cursorPosition - 1] == '('
                            || inputField.text.toString()[cursorPosition - 1] in "×÷+-^"
                    )
        ) {
            updateDisplay(view, "(")
            // 自动识别为左括号 -> 播报“左括号”
            speakOperator("(")
        } else {
            updateDisplay(view, ")")
            // 自动识别为右括号 -> 播报“右括号”
            speakOperator(")")
        }
    }

    fun backspaceButton(view: View) {
        keyVibration(view)
        speak(NumberSpeaker.PHRASE_DELETE)

        var cursorPosition = inputField.selectionStart
        val textLength = inputField.text.length
        var newValue = ""
        var isFunction = false
        var isDecimal = false
        var functionLength = 0

        if (isEqualLastAction) {
            cursorPosition = textLength
        }

        if (cursorPosition != 0 && textLength != 0) {
            // Check if it is a function to delete
            val functionsList =
                listOf("cos⁻¹(", "sin⁻¹(", "tan⁻¹(", "cos(", "sin(", "tan(", "ln(", "log(", "log₂(", "exp(")
            for (function in functionsList) {
                val leftPart = inputField.text.subSequence(0, cursorPosition).toString()
                if (leftPart.endsWith(function)) {
                    newValue = inputField.text.subSequence(0, cursorPosition - function.length)
                        .toString() +
                            inputField.text.subSequence(cursorPosition, textLength).toString()
                    isFunction = true
                    functionLength = function.length - 1
                    break
                }
            }
            // Else
            if (!isFunction) {
                // remove the grouping separator
                val leftPart = inputField.text.subSequence(0, cursorPosition).toString()
                val leftPartWithoutSpaces = leftPart.replace(groupingSeparatorSymbol, "")
                functionLength = leftPart.length - leftPartWithoutSpaces.length

                newValue = leftPartWithoutSpaces.subSequence(0, leftPartWithoutSpaces.length - 1)
                    .toString() +
                        inputField.text.subSequence(cursorPosition, textLength).toString()

                isDecimal = inputField.text[cursorPosition - 1] == decimalSeparatorSymbol[0]
            }

            // Handle decimal deletion as a special case when finding cursor position
            var rightSideCommas = 0
            if (isDecimal && MyPreferences(this).digitGroupingEnabled) {
                val oldString = inputField.text
                var immediateRightDigits = 0
                var index = cursorPosition
                // Find number of digits that were previously to the right of the decimal
                while (index < textLength && oldString[index].isDigit()) {
                    index++
                    immediateRightDigits++
                }
                // Determine how many thousands separators that gives us to our right
                if (immediateRightDigits > 3)
                    rightSideCommas = immediateRightDigits / 3
            }

            val newValueFormatted =
                formatNumberForDisplay(newValue)
            var cursorOffset = newValueFormatted.length - newValue.length - rightSideCommas
            if (cursorOffset < 0) cursorOffset = 0

            inputField.setText(newValueFormatted)
            inputField.setSelection((cursorPosition - 1 + cursorOffset - functionLength).takeIf { it > 0 }
                ?: 0)
        }
    }

    // Check to see if the location of the backspace button should be to the left or default
    private fun checkBackspacePosition() {
        if (MyPreferences(this).moveBackButtonLeft
            && resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            val row = findViewById<TableRow>(R.id.delRow)
            val backButton = row.getChildAt(2)
            if (backButton.id == R.id.backspaceButton) {
                row.removeViewAt(2)
                row.addView(backButton, 0)
            }
        } else if (!MyPreferences(this).moveBackButtonLeft
            && resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            val row = findViewById<TableRow>(R.id.delRow)
            val backButton = row.getChildAt(0)
            // Only move if backspace is in position zero in row.
            if (backButton.id == R.id.backspaceButton) {
                row.removeViewAt(0)
                row.addView(backButton, 2)
            }
        }
    }

    fun scientistModeSwitchButton(view: View) {
        if (MyPreferences(this).keypadLayout == "square") {
            hideScientificMode()
            return
        }
        enableOrDisableScientistMode()
    }

    private fun updateInputDisplay() {
        val expression = inputField.text.toString()
        val formatted = formatNumberForDisplay(expression)
        val cursorPosition = inputField.selectionStart
        inputField.setText(formatted)
        // Set cursor to previous location before resume.
        // Setting text on resume resets cursor to position 0
        inputField.setSelection(cursorPosition)
    }

    // Update settings
    override fun onStop() {
        // 离开界面时停止播报，避免后台继续出声
        stopVoice()
        super.onStop()
    }

    override fun onDestroy() {
        removeKeypadHeightPolicyListener()
        if (::itemTouchHelper.isInitialized) {
            itemTouchHelper.attachToRecyclerView(null)
        }
        fullscreenItemTouchHelper?.attachToRecyclerView(null)
        voiceSpeaker?.release()
        voiceSpeaker = null
        super.onDestroy()
    }

    // ---- 计算区（键盘区）高度策略实现 ----

    /** 仅默认竖屏布局（8 行键盘 + 独立实时计算区）应用该策略；横屏分栏与平板变体保持原样。 */
    private fun hasKeypadHeightPolicyViews(): Boolean {
        if (resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) return false
        if (MyPreferences(this).keypadLayout == "square") return false
        val table = binding.tableLayout
        return binding.scientistModeRow1 != null &&
            binding.displayScrollView != null &&
            table.childCount == 8 &&
            table.getChildAt(0).id == R.id.scientistModeRow1
    }

    private fun contentWidthOfRoot(): Int =
        binding.mainConstraintLayout.width - binding.mainConstraintLayout.paddingLeft - binding.mainConstraintLayout.paddingRight

    private fun contentHeightOfRoot(): Int =
        binding.mainConstraintLayout.height - binding.mainConstraintLayout.paddingTop - binding.mainConstraintLayout.paddingBottom

    private fun topMarginOf(view: View): Int =
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0

    private fun bottomMarginOf(view: View): Int =
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0

    private fun ensureKeypadHeightPolicyListener() {
        if (!hasKeypadHeightPolicyViews()) return
        if (keypadPreDrawListener != null) return
        val listener = ViewTreeObserver.OnPreDrawListener { onKeypadPreDraw() }
        keypadPreDrawListener = listener
        binding.tableLayout.viewTreeObserver.addOnPreDrawListener(listener)
    }

    private fun removeKeypadHeightPolicyListener() {
        keypadPreDrawListener?.let { listener ->
            val vto = binding.tableLayout.viewTreeObserver
            if (vto.isAlive) vto.removeOnPreDrawListener(listener)
        }
        keypadPreDrawListener = null
    }

    /**
     * 绘制前调整底部按键区高度：
     * - ACTIVE：按键区高度 = 科学模式基准总高（row1+row2+row3+底部 5 行，按 26% 参考线计算），保持原交互；
     * - 非 ACTIVE：按键区高度 = 底部 5 行基准高（row1 已隐藏），上方紫色区域（历史记录区 + 实时计算区）自动获得剩余空间。
     */
    private fun onKeypadPreDraw(): Boolean {
        if (!hasKeypadHeightPolicyViews()) return true
        val table = binding.tableLayout
        if (table.width <= 0 || binding.mainConstraintLayout.height <= 0) return true
        val contentWidth = contentWidthOfRoot()
        val contentHeight = contentHeightOfRoot()
        if (contentWidth <= 0 || contentHeight <= 0) return true

        val active = binding.scientistModeRow2.visibility == View.VISIBLE &&
            binding.scientistModeRow3.visibility == View.VISIBLE

        val base = ensureKeypadBaseline(table, contentWidth, contentHeight) ?: return true
        val lp = binding.constraintLayout2.layoutParams as ConstraintLayout.LayoutParams

        if (active) {
            if (keypadCompactApplied || lp.height != base.activeTotalHeight) {
                applyActiveKeypad(base)
                return false
            }
            return true
        }

        if (!keypadCompactApplied || lp.height != base.compactTotalHeight) {
            applyCompactKeypad(base)
            return false
        }
        return true
    }

    private fun ensureKeypadBaseline(table: TableLayout, contentWidth: Int, contentHeight: Int): KeypadBaseline? {
        val cached = keypadBaseline
        if (cached != null && cached.contentWidth == contentWidth && cached.contentHeight == contentHeight) return cached
        val measured = measureActiveBaseline(table, contentHeight)
        keypadBaseline = measured
        return measured
    }

    /**
     * 离屏测量 ACTIVE 等价布局（row1/row2/row3 临时 INVISIBLE 参与测量），得到：
     * - activeTotalHeight：科学模式下按键区总高（按 26% 参考线 + 把手条计算，与原版一致）
     * - basicHeights：底部 5 行普通按键在科学模式下的真实高度
     * - compactTotalHeight：底部 5 行基准总高（普通模式按键区高度）
     */
    private fun measureActiveBaseline(table: TableLayout, contentHeight: Int): KeypadBaseline? {
        val width = table.width
        if (width <= 0) return null
        val stripHeight = resources.getDimensionPixelSize(R.dimen.panel_handle_height)
        val activeTotal = contentHeight - Math.round(contentHeight * ACTIVE_GUIDE_PERCENT) - stripHeight
        if (activeTotal <= 0) return null
        val row1 = binding.scientistModeRow1 ?: return null
        val row2 = binding.scientistModeRow2
        val row3 = binding.scientistModeRow3
        val oldRow1 = row1.visibility
        val oldRow2 = row2.visibility
        val oldRow3 = row3.visibility
        row1.visibility = View.INVISIBLE
        row2.visibility = View.INVISIBLE
        row3.visibility = View.INVISIBLE
        try {
            table.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(activeTotal, View.MeasureSpec.EXACTLY)
            )
            val basicHeights = IntArray(5) { table.getChildAt(3 + it).measuredHeight }
            val basicTop = IntArray(5) { topMarginOf(table.getChildAt(3 + it)) }
            val basicBottom = IntArray(5) { bottomMarginOf(table.getChildAt(3 + it)) }
            var compactTotal = table.paddingTop + table.paddingBottom
            for (i in 0..4) compactTotal += basicHeights[i] + basicTop[i] + basicBottom[i]
            return KeypadBaseline(
                contentWidth = contentWidthOfRoot(),
                contentHeight = contentHeightOfRoot(),
                paddingTop = table.paddingTop,
                paddingBottom = table.paddingBottom,
                basicHeights = basicHeights,
                basicTopMargins = basicTop,
                basicBottomMargins = basicBottom,
                activeTotalHeight = activeTotal,
                compactTotalHeight = compactTotal
            )
        } catch (_: Exception) {
            return null
        } finally {
            row1.visibility = oldRow1
            row2.visibility = oldRow2
            row3.visibility = oldRow3
            table.requestLayout()
        }
    }

    /** 普通运算模式：按键区高度固定为底部 5 行基准总高，贴底显示；上方紫色区域自动扩展给历史记录区与实时计算区。 */
    private fun applyCompactKeypad(base: KeypadBaseline) {
        val lp = binding.constraintLayout2.layoutParams as ConstraintLayout.LayoutParams
        lp.height = base.compactTotalHeight
        lp.topToTop = ConstraintLayout.LayoutParams.UNSET
        lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
        lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
        lp.topMargin = 0
        binding.constraintLayout2.layoutParams = lp
        keypadCompactApplied = true
        binding.constraintLayout2.requestLayout()
    }

    /** 科学模式：按键区恢复为科学模式基准总高（row1+row2+row3+底部 5 行），保持原有布局与交互。 */
    private fun applyActiveKeypad(base: KeypadBaseline) {
        val lp = binding.constraintLayout2.layoutParams as ConstraintLayout.LayoutParams
        lp.height = base.activeTotalHeight
        lp.topToTop = ConstraintLayout.LayoutParams.UNSET
        lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
        lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
        lp.topMargin = 0
        binding.constraintLayout2.layoutParams = lp
        keypadCompactApplied = false
        binding.constraintLayout2.requestLayout()
    }

    // ---- 横屏左右互换（仅横屏原生布局） ----

    /** 当前布局是否带“互换布局”气泡（仅横屏原生布局有）。 */
    private fun supportsLandscapeKeypadSwap(): Boolean = binding.layoutSwapFab != null

    /** 点击“互换布局”气泡：按键区与显示栏左右互换，并持久化选择。 */
    private fun toggleLandscapeKeypadSide() {
        if (!supportsLandscapeKeypadSwap()) return
        val preferences = MyPreferences(this)
        preferences.landscapeKeypadOnLeft = !preferences.landscapeKeypadOnLeft
        if (isHistoryExpansionVisible()) collapseHistoryExpansion()
        applyLandscapeKeypadSide()
    }

    /**
     * 应用横屏左右布局（仅横屏生效，竖屏直接返回）：
     * - 默认（landscapeKeypadOnLeft=false）：显示栏在左、按键栏在右，气泡组在显示栏左上角（屏幕左上），顺序 菜单/语音/互换；
     * - 互换后（true）：按键栏在左、显示栏在右，气泡组在显示栏左上角（实时计算区左侧），顺序 互换/语音/菜单。
     * 左右位置只由该偏好决定，不随重力感应变化。
     */
    private fun applyLandscapeKeypadSide() {
        val bubbleBar = binding.topActionBubbles ?: return
        val swapFab = binding.layoutSwapFab ?: return
        val panel = binding.historyCalcPanel ?: return
        val keypad = binding.constraintLayout2
        val keypadOnLeft = MyPreferences(this).landscapeKeypadOnLeft

        val panelLp = panel.layoutParams as ConstraintLayout.LayoutParams
        val keypadLp = keypad.layoutParams as ConstraintLayout.LayoutParams
        if (keypadOnLeft) {
            keypadLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            keypadLp.endToStart = R.id.historyCalcPanel
            keypadLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
            keypadLp.endToEnd = ConstraintLayout.LayoutParams.UNSET

            panelLp.startToEnd = R.id.constraintLayout2
            panelLp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            panelLp.startToStart = ConstraintLayout.LayoutParams.UNSET
            panelLp.endToStart = ConstraintLayout.LayoutParams.UNSET
        } else {
            panelLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            panelLp.endToStart = R.id.constraintLayout2
            panelLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
            panelLp.endToEnd = ConstraintLayout.LayoutParams.UNSET

            keypadLp.startToEnd = R.id.historyCalcPanel
            keypadLp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            keypadLp.startToStart = ConstraintLayout.LayoutParams.UNSET
            keypadLp.endToStart = ConstraintLayout.LayoutParams.UNSET
        }
        panel.layoutParams = panelLp
        keypad.layoutParams = keypadLp

        // 气泡组统一放在显示栏左上角（实时计算区左侧）：
        // 按键在左时显示栏在右，贴显示栏起始边；按键在右时显示栏在左，贴父容器起始边
        val density = resources.displayMetrics.density
        val edgeMargin = (8 * density).toInt()
        val bubbleLp = bubbleBar.layoutParams as ConstraintLayout.LayoutParams
        bubbleLp.startToStart = if (keypadOnLeft) {
            R.id.historyCalcPanel
        } else {
            ConstraintLayout.LayoutParams.PARENT_ID
        }
        bubbleLp.endToEnd = ConstraintLayout.LayoutParams.UNSET
        bubbleLp.marginStart = edgeMargin
        bubbleLp.marginEnd = 0
        bubbleBar.layoutParams = bubbleLp

        // 气泡顺序：按键在右 [菜单, 语音, 互换]；按键在左 [互换, 语音, 菜单]
        val menu = binding.menuButton
        val voice = binding.voiceFab ?: swapFab
        val order = if (keypadOnLeft) listOf(swapFab, voice, menu) else listOf(menu, voice, swapFab)
        val gap = (8 * density).toInt()
        bubbleBar.removeAllViews()
        order.forEachIndexed { index, view ->
            val lp = view.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            lp.marginStart = 0
            lp.marginEnd = if (index < order.lastIndex) gap else 0
            view.layoutParams = lp
            bubbleBar.addView(view)
        }
        bubbleBar.requestLayout()
        panel.requestLayout()
        keypad.requestLayout()
    }

    private fun applyKeypadLayoutPreference() {
        val squareMode = MyPreferences(this).keypadLayout == "square"
        val squareGrid = findViewById<View>(R.id.squareKeypadLayout) ?: return
        applySquareColorPalette(squareMode)
        if (squareMode) {
            removeKeypadHeightPolicyListener()
            binding.tableLayout.visibility = View.GONE
            squareGrid.visibility = View.VISIBLE
            hideScientificMode()
            val lp = binding.constraintLayout2.layoutParams as ConstraintLayout.LayoutParams
            lp.height = 0
            lp.topToTop = ConstraintLayout.LayoutParams.UNSET
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            lp.topMargin = 0
            binding.constraintLayout2.layoutParams = lp
            squareGrid.post {
                val width = contentWidthOfRoot()
                val cell = (width / 4).coerceAtLeast(1)
                val gp = squareGrid.layoutParams
                gp.width = cell * 4
                gp.height = cell * 5
                squareGrid.layoutParams = gp
                val containerParams = binding.constraintLayout2.layoutParams
                containerParams.height = cell * 5
                binding.constraintLayout2.layoutParams = containerParams
                binding.constraintLayout2.requestLayout()
            }
        } else {
            binding.tableLayout.visibility = View.VISIBLE
            squareGrid.visibility = View.GONE
            keypadCompactApplied = false
            keypadBaseline = null
            ensureKeypadHeightPolicyListener()
        }
    }

    private fun resolveThemeColor(attrRes: Int, fallbackRes: Int): Int {
        val value = android.util.TypedValue()
        return if (theme.resolveAttribute(attrRes, value, true)) {
            if (value.resourceId != 0) ContextCompat.getColor(this, value.resourceId) else value.data
        } else {
            ContextCompat.getColor(this, fallbackRes)
        }
    }

    /**
     * 方块布局使用固定的深色配色；切回原生布局时恢复由主题属性控制的配色。
     */
    private fun applySquareColorPalette(enabled: Boolean) {
        val density = resources.displayMetrics.density
        val pad = ((0.5f * density).toInt()).coerceAtLeast(1)
        val keyColor = ContextCompat.getColor(this, R.color.square_key_color)
        val operatorColor = ContextCompat.getColor(this, R.color.square_key_operator_color)
        val clearColor = ContextCompat.getColor(this, R.color.square_key_clear_color)
        val backspaceColor = ContextCompat.getColor(this, R.color.square_key_backspace_color)
        val equalsColor = ContextCompat.getColor(this, R.color.square_key_equals_color)
        val keyTextColor = ContextCompat.getColor(this, R.color.square_key_text_color)
        val panelColor = ContextCompat.getColor(this, R.color.square_panel_color)
        val panelTextColor = ContextCompat.getColor(this, R.color.square_panel_text_color)
        val noteTextColor = ContextCompat.getColor(this, R.color.square_note_text_color)
        val separatorColor = ContextCompat.getColor(this, R.color.square_separator_color)

        val squareGrid = findViewById<View>(R.id.squareKeypadLayout)
        squareGrid?.background = if (enabled) android.graphics.drawable.ColorDrawable(separatorColor) else null

        val keyButtonIds = intArrayOf(
            R.id.squareClearButton, R.id.squareParenthesesButton, R.id.squarePercentButton,
            R.id.squareDivideButton, R.id.squareSevenButton, R.id.squareEightButton,
            R.id.squareNineButton, R.id.squareMultiplyButton, R.id.squareFourButton,
            R.id.squareFiveButton, R.id.squareSixButton, R.id.squareSubtractButton,
            R.id.squareOneButton, R.id.squareTwoButton, R.id.squareThreeButton,
            R.id.squareAddButton, R.id.squareZeroButton, R.id.squarePointButton,
            R.id.squareBackspaceButton, R.id.squareEqualsButton
        )
        for (id in keyButtonIds) {
            val button = findViewById<View>(id) ?: continue
            button.backgroundTintList = if (enabled) {
                android.content.res.ColorStateList.valueOf(keyColor)
            } else {
                null
            }
            if (enabled) {
                if (button is android.widget.ImageButton) {
                    button.imageTintList = android.content.res.ColorStateList.valueOf(keyTextColor)
                } else if (button is android.widget.TextView) {
                    button.setTextColor(keyTextColor)
                }
            }
            if (enabled) {
                val color = when (id) {
                    R.id.squareClearButton -> clearColor
                    R.id.squareBackspaceButton -> backspaceColor
                    R.id.squareEqualsButton -> equalsColor
                    R.id.squareParenthesesButton, R.id.squarePercentButton,
                    R.id.squareDivideButton, R.id.squareMultiplyButton,
                    R.id.squareSubtractButton, R.id.squareAddButton -> operatorColor
                    else -> keyColor
                }
                button.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            }
            if (enabled) {
                button.setPadding(pad, pad, pad, pad)
            }
        }

        val nativePanelColor = resolveThemeColor(R.attr.foreground_color, R.color.foreground_color)
        val nativeTextColor = resolveThemeColor(R.attr.text_color, R.color.text_color)
        val nativeSecondTextColor = resolveThemeColor(R.attr.text_second_color, R.color.text_second_color)
        val nativeOverlayBackground = if (enabled) {
            android.graphics.drawable.ColorDrawable(panelColor)
        } else {
            ContextCompat.getDrawable(this, R.drawable.display_background)
        }
        binding.historyCalcPanel?.background = nativeOverlayBackground
        binding.historyRecylcleView.setBackgroundColor(if (enabled) panelColor else nativePanelColor)
        binding.displayScrollView?.setBackgroundColor(if (enabled) panelColor else nativePanelColor)
        binding.inlineInput?.setTextColor(if (enabled) panelTextColor else nativeTextColor)
        binding.inlineInput?.resultColor = if (enabled) panelTextColor else nativeSecondTextColor
        binding.noHistoryText.setTextColor(if (enabled) panelTextColor else nativeTextColor)
        binding.fullscreenHistoryOverlay?.setBackgroundColor(if (enabled) panelColor else nativePanelColor)
        binding.fullscreenHistoryRecyclerView?.setBackgroundColor(if (enabled) panelColor else nativePanelColor)
        binding.fullscreenNoHistoryText?.setTextColor(if (enabled) panelTextColor else nativeTextColor)

        historyAdapter.squarePalette = enabled
        historyAdapter.notifyDataSetChanged()
    }
    // Method to add padding to app window to accommodate system bars
    override fun onResume() {
        super.onResume()

        if (MyPreferences(this).keypadLayout != "square") {
            // 竖屏与横屏统一按设置应用科学模式：科学模式显示 8 行，普通模式只显示底部 5 行
            val storedType = MyPreferences(this).scientificMode
            scientificModeType = ScientificMode.getScientificModeType(storedType)
            manageScientificMode(scientificModeType)
        }

        fixView()
        updateVoiceFabState()
        applyLandscapeKeypadSide()

        // 计算区高度策略（仅默认竖屏布局生效）
        ensureKeypadHeightPolicyListener()


        // Update the theme：主题样式与当前实例不一致时无动画重建，并跳过旧实例其余初始化
        val themes = Themes(this)
        if (currentTheme != themes.getTheme()) {
            // 用 recreate() 而非 finish()+startActivity()，避免重建时创建新的任务栈导致画面跳变
            recreate()
            overridePendingTransition(0, 0)
            return
        }

        updateResultDisplay()
        updateInputDisplay()

        // Split the parentheses button (if option is enabled)
        if (MyPreferences(this).splitParenthesisButton) {
            // Hide the AC button
            binding.clearButton.visibility = View.GONE
            binding.parenthesesButton.visibility = View.GONE

            // Display the left & right parenthesis buttons
            binding.leftParenthesisButton?.visibility = View.VISIBLE
            binding.rightParenthesisButton?.visibility = View.VISIBLE
        } else {
            // Display the AC button
            binding.clearButton.visibility = View.VISIBLE
            binding.parenthesesButton.visibility = View.VISIBLE

            // Hide the left & right parenthesis buttons
            binding.leftParenthesisButton?.visibility = View.GONE
            binding.rightParenthesisButton?.visibility = View.GONE
        }

        // Prevent phone from sleeping while the app is in foreground
        view.keepScreenOn = MyPreferences(this).preventPhoneFromSleepingMode

        // 仅当历史数据或历史条数上限变化时才裁剪并重新绑定历史列表
        syncHistoryWithPreferences()

        // Disable history list if setting enabled (计算区面板保持可用)
        checkEmptyHistoryForNoHistoryLabel()
        applyKeypadLayoutPreference()

        // Check backspace location preference
        checkBackspacePosition()

        // Disable the keyboard on display EditText
        inputField.showSoftInputOnFocus = false

        // Enable the possibility to show the activity on the lock screen
        val canShowOnLockScreen = MyPreferences(this).showOnLockScreen
        handleOnLockScreenAppStatus(canShowOnLockScreen)
}

    /** 历史数据或上限变化时裁剪并重载列表；未变化则直接返回，避免每次 onResume 解析/重写历史 JSON。 */
    private fun syncHistoryWithPreferences(force: Boolean = false) {
        val prefs = MyPreferences(this)
        val currentHistoryRaw = prefs.historyRaw
        val currentHistorySize = prefs.historySize
        if (!force && currentHistoryRaw == lastLoadedHistoryRaw && currentHistorySize == lastLoadedHistorySize) {
            return
        }
        val historySize = currentHistorySize!!.toInt()
        while (historySize != -1 && historyAdapter.itemCount >= historySize && historyAdapter.itemCount > 0) {
            historyAdapter.removeFirstHistoryElement()
        }
        val history = prefs.getHistory()
        var trimmed = false
        while (historySize > 0 && history.size > historySize) {
            history.removeAt(0)
            trimmed = true
        }
        if (trimmed) prefs.saveHistory(history)
        historyAdapter.reloadHistory()
        lastLoadedHistoryRaw = prefs.historyRaw
        lastLoadedHistorySize = prefs.historySize
        updateLandscapeHistoryArchiveBar()
    }

    fun checkEmptyHistoryForNoHistoryLabel() {
        val historyDisabled = MyPreferences(this).historySize!!.toInt() == 0
        if (historyDisabled) {
            binding.historyRecylcleView.visibility = View.GONE
            binding.noHistoryText.visibility = View.GONE
            binding.fullscreenHistoryRecyclerView?.visibility = View.GONE
            binding.fullscreenNoHistoryText?.visibility = View.GONE
            binding.historyArchiveBar?.root?.visibility = View.INVISIBLE
            if (isHistoryExpansionVisible()) collapseHistoryExpansion()
            return
        }

        val isEmpty = historyAdapter.itemCount == 0
        binding.historyRecylcleView.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.noHistoryText.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.fullscreenHistoryRecyclerView?.visibility =
            if (isEmpty) View.GONE else View.VISIBLE
        binding.fullscreenNoHistoryText?.visibility =
            if (isEmpty) View.VISIBLE else View.GONE
        updateLandscapeHistoryArchiveBar()
    }

    private fun manageScientificMode(scientificModeTypes: ScientificModeTypes) {
        when (scientificModeTypes) {
            ScientificModeTypes.OFF -> hideScientificMode()
            ScientificModeTypes.ACTIVE -> enableOrDisableScientistMode(true)
            ScientificModeTypes.NOT_ACTIVE -> enableOrDisableScientistMode(false)
        }
    }


    private fun enableOrDisableScientistMode(isEnabled: Boolean) {
        val imageId = if (isEnabled) R.drawable.ic_baseline_keyboard_arrow_up_24 else R.drawable.ic_baseline_keyboard_arrow_down_24
        // 普通运算模式（isEnabled=false）不显示 row1（开根号/π/平方/阶乘/展开按钮）
        binding.scientistModeRow1?.isVisible = isEnabled
        binding.scientistModeRow2.isVisible = isEnabled
        binding.scientistModeRow3.isVisible = isEnabled
        binding.degreeTextView.visibility = View.VISIBLE
        binding.scientistModeSwitchButton?.setImageResource(imageId)

        if (isDegreeModeActivated) {
            binding.degreeButton.text = getString(R.string.radian)
            binding.degreeTextView.text = getString(R.string.degree)
        } else {
            binding.degreeButton.text = getString(R.string.degree)
            binding.degreeTextView.text = getString(R.string.radian)
        }

    }

    private fun hideScientificMode() {
        binding.scientistModeRow1?.visibility = View.GONE
        binding.scientistModeRow2.visibility = View.GONE
        binding.scientistModeRow3.visibility = View.GONE
        binding.degreeTextView.visibility = View.GONE
    }

    fun fixView() {
        // 内容绘制到系统栏区域，由布局自身显示背景，避免状态栏出现独立色带。
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        // 允许窗口内容延伸到刘海/挖孔区域，避免横屏时挖孔一侧被系统留出黑条
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(
                left = systemBars.left,
                top = systemBars.top,
                right = systemBars.right,
                bottom = systemBars.bottom
            )
            insets
        }
        updateSystemBarAppearance()
    }

    private fun isSquareLayoutActive(): Boolean =
        MyPreferences(this).keypadLayout == "square"

    private fun topBackgroundColor(): Int {
        return if (isSquareLayoutActive()) {
            ContextCompat.getColor(this, R.color.square_panel_color)
        } else {
            resolveThemeColor(R.attr.foreground_color, R.color.foreground_color)
        }
    }

    private fun updateSystemBarAppearance() {
        val topColor = topBackgroundColor()
        val lightBackground = androidx.core.graphics.ColorUtils.calculateLuminance(topColor) > 0.5
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = lightBackground
        insetsController.isAppearanceLightNavigationBars = lightBackground
        view.setBackgroundColor(topColor)
        binding.historyCalcPanel?.setBackgroundColor(
            if (isSquareLayoutActive()) {
                ContextCompat.getColor(this, R.color.square_panel_color)
            } else {
                resolveThemeColor(R.attr.foreground_color, R.color.foreground_color)
            }
        )
        binding.historyCalcPanel?.clipToPadding = false
        binding.historyCalcPanel?.clipChildren = false
    }
}

















