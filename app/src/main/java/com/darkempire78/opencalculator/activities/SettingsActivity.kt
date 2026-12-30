package com.darkempire78.opencalculator.activities

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.darkempire78.opencalculator.MyPreferences
import com.darkempire78.opencalculator.R
import com.darkempire78.opencalculator.Themes
import com.darkempire78.opencalculator.util.LocalVoiceSpeaker
import com.darkempire78.opencalculator.util.NumberSpeaker
import com.darkempire78.opencalculator.util.ScientificMode
import com.darkempire78.opencalculator.util.SpeechRatePreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // 在 inflate 之前应用日夜模式，避免主题切换重建时 ?attr/ 解析失败
        val themes = Themes(this)
        themes.applyDayNightOverride()
        super.onCreate(savedInstanceState)

        setTheme(themes.getTheme())

        // Fix view for SDK 35
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())

            v.updatePadding(
                left = systemBars.left,
                top = systemBars.top,
                right = systemBars.right,
                bottom = systemBars.bottom
            )

            // Return the insets to allow other listeners to consume them
            insets
        }

        setContentView(R.layout.settings_activity)

        // 异步提交偏好 Fragment，避免 onCreate 同步 inflate 全部设置项阻塞首帧
        if (savedInstanceState == null) {
            supportFragmentManager
                    .beginTransaction()
                    .replace(R.id.settings, SettingsFragment())
                    .commit()
        }
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        // 轻量淡入替代 320ms 全屏圆形揭示，减少从主界面跳转的等待感
        if (savedInstanceState == null) {
            findViewById<View>(R.id.settingsRoot).apply {
                alpha = 0f
                animate().alpha(1f).setDuration(120L).start()
            }
        }
        // 状态栏/导航栏与页面底色一致（深色下即主界面底色），避免出现独立色带
        val settingsBackground = resolveThemeColor(
            R.attr.settings_background_color,
            R.color.background_color
        )
        window.statusBarColor = settingsBackground
        window.navigationBarColor = settingsBackground
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(settingsBackground))
        val lightBackground = androidx.core.graphics.ColorUtils.calculateLuminance(settingsBackground) > 0.5
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBackground
            isAppearanceLightNavigationBars = lightBackground
        }

        // back button（与进入设置时的无动画跳转对称，避免主题切换后返回动画叠加重建）
        findViewById<ImageView>(R.id.settings_back_button).setOnClickListener {
            finish()
            overridePendingTransition(0, 0)
        }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
                overridePendingTransition(0, 0)
            }
        })

    }

    private fun resolveThemeColor(attrRes: Int, fallbackRes: Int): Int {
        val a = theme.obtainStyledAttributes(intArrayOf(attrRes))
        val color = a.getColor(0, ContextCompat.getColor(this, fallbackRes))
        a.recycle()
        return color
    }

    class SettingsFragment : PreferenceFragmentCompat() {

        private var previewSpeaker: LocalVoiceSpeaker? = null
        private var speechRatePreference: Preference? = null

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            // 去掉外层 NestedScrollView 后，由偏好列表自身滚动并保留底部留白
            val bottomPadding = resources.getDimensionPixelSize(R.dimen.settings_list_bottom_padding)
            view.findViewById<androidx.recyclerview.widget.RecyclerView>(android.R.id.list)?.apply {
                setPadding(paddingLeft, paddingTop, paddingRight, bottomPadding)
                clipToPadding = false
            }
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.root_preferences, rootKey)

            // Theme button
            val appThemePreference = findPreference<Preference>("darkempire78.opencalculator.APP_THEME_SELECTOR")

            appThemePreference?.summary = Themes(this.requireContext()).getThemeNameFromId(
                MyPreferences(this.requireContext()).theme)

            appThemePreference?.setOnPreferenceClickListener {
                Themes.openDialogThemeSelector(this.requireContext())
                true
            }



            val layoutPreference = findPreference<Preference>("darkempire78.opencalculator.KEYPAD_LAYOUT")
            if (layoutPreference != null) {
                val prefs = MyPreferences(requireContext())
                val updateSummary = {
                    layoutPreference.summary = getString(
                        if (prefs.keypadLayout == "square") R.string.settings_general_layout_square
                        else R.string.settings_general_layout_native
                    )
                }
                updateSummary()
                layoutPreference.setOnPreferenceClickListener {
                    val labels = arrayOf(
                        getString(R.string.settings_general_layout_native),
                        getString(R.string.settings_general_layout_square)
                    )
                    var selectedIndex = if (prefs.keypadLayout == "square") 1 else 0
                    val dialog = MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.settings_general_layout)
                        .setSingleChoiceItems(labels, selectedIndex) { dialogInterface, which ->
                            // 先更新当前选择状态，避免关闭重建或下次打开时仍显示旧复选框。
                            selectedIndex = which
                            (dialogInterface as? androidx.appcompat.app.AlertDialog)
                                ?.listView
                                ?.setItemChecked(which, true)
                            prefs.keypadLayout = if (which == 1) "square" else "native"
                            updateSummary()
                            dialogInterface.dismiss()
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .create()
                    dialog.setOnShowListener {
                        // 有些设备的 Material 对话框首次显示时不会同步选中项，这里显式同步一次。
                        dialog.listView?.setItemChecked(selectedIndex, true)
                        dialog.listView?.invalidateViews()
                    }
                    dialog.show()
                    true
                }
            }
            // Scientific mode selector
            val scientificModeTypesSystemPreference =
                findPreference<Preference>("darkempire78.opencalculator.SCIENTIFIC_MODE_ENABLED_BY_DEFAULT")

            val storedType = MyPreferences(requireContext()).scientificMode
           val scientificModeType = ScientificMode.getScientificModeType(storedType)
            val typeDescription=ScientificMode.getScientificModeTypeDescription(requireContext(),scientificModeType)
            scientificModeTypesSystemPreference?.summary = typeDescription
            scientificModeTypesSystemPreference?.setOnPreferenceClickListener {
                openDialogScientificModeSelector(this.requireContext())
                true
            }

            // Voice preferences.
            // Summaries of the voice switches / rate list are handled by the framework
            // (useSimpleSummaryProvider) while the preference is created, never inside a
            // RecyclerView onBindViewHolder callback. Setting a summary during binding calls
            // notifyChanged() while the list is computing a layout and crashes with
            // "Cannot call this method while RecyclerView is computing a layout or scrolling".
            speechRatePreference = findPreference<Preference>(MyPreferences.KEY_VOICE_SPEECH_RATE_PRESET)
            val currentSpeechRate = MyPreferences(requireContext()).voiceSpeechRatePreset
            speechRatePreference?.summary = SpeechRatePreference.labelOf(currentSpeechRate)
            speechRatePreference?.setOnPreferenceClickListener {
                showVoiceSpeechRateDialog()
                true
            }

            val previewPreference = findPreference<Preference>(MyPreferences.KEY_VOICE_PREVIEW)
            previewPreference?.setOnPreferenceClickListener {
                val context = requireContext().applicationContext
                val preset = MyPreferences(context).voiceSpeechRatePreset
                // Reuse one speaker so repeated taps interrupt the previous preview.
                val speaker = previewSpeaker ?: LocalVoiceSpeaker(context).also { previewSpeaker = it }
                val previewTokens = NumberSpeaker.tokensForNumber("1") +
                    NumberSpeaker.tokensForOperatorKey("+") +
                    NumberSpeaker.tokensForNumber("1") +
                    NumberSpeaker.PHRASE_EQUALS +
                    NumberSpeaker.tokensForNumber("2")
                speaker.speak(previewTokens, preset)
                true
            }
            findPreference<Preference>("darkempire78.opencalculator.ABOUT")
                ?.setOnPreferenceClickListener {
                    startActivity(Intent(requireContext(), AboutActivity::class.java), null)
                    true
                }
        }

        override fun onPause() {
            previewSpeaker?.stop()
            super.onPause()
        }

        override fun onDestroy() {
            previewSpeaker?.release()
            previewSpeaker = null
            super.onDestroy()
        }

        private fun showVoiceSpeechRateDialog() {
            val preferences = MyPreferences(requireContext())
            val currentPreset = preferences.voiceSpeechRatePreset
            val dialogView = layoutInflater.inflate(R.layout.voice_speech_rate_dialog, null)
            val group = dialogView.findViewById<RadioGroup>(R.id.voiceSpeechRateGroup)
            val optionIds = listOf(
                R.id.voice_rate_0,
                R.id.voice_rate_1,
                R.id.voice_rate_2,
                R.id.voice_rate_3,
                R.id.voice_rate_4,
                R.id.voice_rate_5
            )
            optionIds.forEachIndexed { index, id ->
                dialogView.findViewById<RadioButton>(id).isChecked = index == currentPreset
            }

            val dialog = MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_voice_speech_rate)
                .setView(dialogView)
                .setNegativeButton(android.R.string.cancel, null)
                .create()
            group.setOnCheckedChangeListener { _, checkedId ->
                val selectedPreset = optionIds.indexOf(checkedId)
                if (selectedPreset >= 0) {
                    preferences.voiceSpeechRatePreset = selectedPreset
                    speechRatePreference?.summary = SpeechRatePreference.labelOf(selectedPreset)
                    dialog.dismiss()
                }
            }
            dialog.show()
        }


        private fun reloadActivity(context: Context) {
            (context as Activity).finish()
            ContextCompat.startActivity(context, context.intent, null)
            context.overridePendingTransition(0, 0)
        }

        private fun openDialogScientificModeSelector(context: Context) {

            val preferences = MyPreferences(context)

            val builder = MaterialAlertDialogBuilder(context)
            builder.background = ContextCompat.getDrawable(context, R.drawable.rounded)

            val scientificMode = hashMapOf(
                0 to context.getString(R.string.settings_general_scientific_mode_deactivate_desc),
                1 to context.getString(R.string.settings_general_scientific_mode_desc),
                2 to context.getString(R.string.settings_general_scientific_mode_hide_desc)
            )

            val checkedItem = preferences.scientificMode

            builder.setSingleChoiceItems(
                scientificMode.values.toTypedArray(),
                checkedItem
            ) { dialog, which ->
                when (which) {
                    0 -> {
                        preferences.scientificMode = 0
                    }

                    1 -> {
                        preferences.scientificMode = 1
                    }

                    2-> {
                        preferences.scientificMode = 2
                    }

                }
                dialog.dismiss()
                reloadActivity(requireContext())
            }
            val dialog = builder.create()
            dialog.show()
        }
    }
}

