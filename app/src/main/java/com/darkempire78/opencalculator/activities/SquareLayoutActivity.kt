package com.darkempire78.opencalculator.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.GridLayout
import com.darkempire78.opencalculator.MyPreferences
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.darkempire78.opencalculator.R
import com.darkempire78.opencalculator.calculator.Calculator
import com.darkempire78.opencalculator.calculator.parser.Expression
import com.darkempire78.opencalculator.history.History
import com.darkempire78.opencalculator.history.HistoryAdapter
import com.darkempire78.opencalculator.widget.InlineResultEditText
import java.math.BigDecimal

class SquareLayoutActivity : AppCompatActivity() {
    private lateinit var input: InlineResultEditText
    private lateinit var history: HistoryAdapter
    private var calculationResult = BigDecimal.ZERO

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_square)
        input = findViewById(R.id.squareInput)
        history = HistoryAdapter(mutableListOf(), { _, _, _, _ -> }, { _, _, _, _ -> }, { }, this)
        history.updateHistoryList()
        findViewById<RecyclerView>(R.id.squareHistory).apply {
            layoutManager = LinearLayoutManager(this@SquareLayoutActivity).apply { stackFromEnd = true }
            adapter = history
        }
        setUpButtons()
        val grid = findViewById<GridLayout>(R.id.squareKeypadLayout)
        grid.post {
            val cellSize = grid.width / 4
            val params = grid.layoutParams
            params.height = cellSize * 5
            grid.layoutParams = params
        }
    }

    private fun setUpButtons() {
        val keys = mapOf(
            R.id.squareClearButton to "AC", R.id.squareParenthesesButton to "()", R.id.squarePercentButton to "%",
            R.id.squareDivideButton to "÷", R.id.squareSevenButton to "7", R.id.squareEightButton to "8",
            R.id.squareNineButton to "9", R.id.squareMultiplyButton to "×", R.id.squareFourButton to "4",
            R.id.squareFiveButton to "5", R.id.squareSixButton to "6", R.id.squareSubtractButton to "−",
            R.id.squareOneButton to "1", R.id.squareTwoButton to "2", R.id.squareThreeButton to "3",
            R.id.squareAddButton to "+", R.id.squareZeroButton to "0", R.id.squarePointButton to ".",
            R.id.squareEqualsButton to "="
        )
        keys.forEach { (id, key) -> findViewById<View>(id).setOnClickListener { onKey(key) } }
        findViewById<View>(R.id.squareBackspaceButton).setOnClickListener {
            val value = input.text.toString()
            if (value.isNotEmpty()) input.setText(value.dropLast(1))
        }
        findViewById<View>(R.id.squareMenuButton).setOnClickListener { showMenu() }
    }

    private fun onKey(key: String) {
        when (key) {
            "AC" -> input.setText("")
            "()" -> {
                val text = input.text?.toString().orEmpty()
                input.append(if (text.count { it == '(' } > text.count { it == ')' }) ")" else "(")
            }
            "=" -> {
                val expression = input.text.toString().trimEnd('+', '-', '−', '×', '÷', '%', '.')
                if (expression.isNotEmpty()) {
                    calculationResult = runCatching {
                        Calculator(10).evaluate(Expression().getCleanExpression(expression, ".", ","), true)
                    }.getOrDefault(BigDecimal.ZERO)
                    input.setText(calculationResult.toString())
                    history.appendOneHistoryElement(
                        History(expression, calculationResult.toString(), System.currentTimeMillis().toString())
                    )
                }
            }
            else -> input.append(key)
        }
    }

    private fun showMenu() {
        PopupMenu(this, findViewById(R.id.squareMenuButton)).apply {
            menu.add("设置").setOnMenuItemClickListener {
                startActivity(Intent(this@SquareLayoutActivity, SettingsActivity::class.java), null)
                true
            }
            menu.add("关于").setOnMenuItemClickListener {
                startActivity(Intent(this@SquareLayoutActivity, AboutActivity::class.java), null)
                true
            }
            menu.add("清空历史").setOnMenuItemClickListener {
                history.clearHistory()
                MyPreferences(this@SquareLayoutActivity).saveHistory(mutableListOf())
                true
            }
        }.show()
    }
}
