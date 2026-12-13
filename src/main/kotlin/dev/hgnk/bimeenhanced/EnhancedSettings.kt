@file:Suppress("DEPRECATION") // The supported IME builds settings with android.preference.

package dev.hgnk.bimeenhanced

import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.graphics.Typeface
import android.preference.Preference
import android.preference.PreferenceActivity
import android.preference.PreferenceGroup
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

private const val MENU_TITLE = "BaiduIME-Enhanced 设置"
private const val MENU_KEY = "dev.hgnk.bimeenhanced.settings"

internal class EnhancedSettings(app: Application) {
    private val prefs = app.getSharedPreferences(MENU_KEY, Context.MODE_PRIVATE)
    private val launcher = LauncherIcon(app.packageManager, prefs)

    // One consistent snapshot for this process. Baidu caches its tabs and menu across activities.
    val active = read()

    private fun read() = Options(Feature.entries.filterTo(mutableSetOf()) {
        // Use the actual component state so an external restore is never undone on restart.
        if (it == Feature.HIDE_LAUNCHER) guarded("launcher state") { launcher.hidden() } == true
        else prefs.getBoolean(it.key, it.defaultOn)
    }, Limit.entries.mapNotNull { field ->
        val value = prefs.getInt(field.key, 0)
        if (value in 1..field.maximum) field to value else null
    }.toMap())

    fun install(hooks: HostHooks) {
        // The IME removes and rebuilds preferences during onResume, including the root page.
        for (page in listOf("ImeMainConfigActivity", "ImeSubConfigActivity")) {
            hooks.bind(page, "onResume", Void.TYPE) { chain ->
                val result = chain.proceed()
                guarded("settings page") {
                    val activity = chain.thisObject as PreferenceActivity
                    val screen = activity.preferenceScreen ?: return@guarded
                    if (activity.isFinishing || activity.isDestroyed) return@guarded
                    if (page == "ImeMainConfigActivity") {
                        prune(screen)
                        addMenu(activity, screen)
                    } else if (active.hideWriter && screen.key == "pref_key_ai_chat_setting") {
                        activity.finish()
                    } else {
                        prune(screen)
                    }
                }
                result
            }
        }
        hooks.bind("ImeSettingsSearchActivity", "onTextChange",
            java.lang.Boolean.TYPE, CharSequence::class.java) { chain ->
            val result = chain.proceed()
            guarded("settings search") {
                (chain.thisObject as PreferenceActivity).preferenceScreen?.let(::prune)
            }
            result
        }
    }

    private fun prune(group: PreferenceGroup) {
        for (index in group.preferenceCount - 1 downTo 0) {
            val item = group.getPreference(index)
            if (active.blocksSetting(item.key)) group.removePreference(item)
            else if (item is PreferenceGroup) prune(item)
        }
    }

    private fun addMenu(activity: PreferenceActivity, screen: PreferenceGroup) {
        if (screen.findPreference(MENU_KEY) != null) return
        val entry = Preference(activity).apply {
            key = MENU_KEY
            isPersistent = false
            order = -1
            title = MENU_TITLE
            setOnPreferenceClickListener {
                guarded("settings dialog") { show(activity) }
                true
            }
        }
        screen.addPreference(entry)
    }

    private fun show(activity: PreferenceActivity) {
        val saved = read()
        val builder = AlertDialog.Builder(activity)
        val context = builder.context
        fun dp(n: Int) = (context.resources.displayMetrics.density * n).roundToInt()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true
            setPadding(dp(24), dp(6), dp(24), dp(8))
        }
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(panel)
        }
        fun heading(title: String) = panel.addView(TextView(context).apply {
            text = title
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        })
        fun note(message: String) = panel.addView(TextView(context).apply {
            text = message
            textSize = 13f
            setPadding(0, dp(4), 0, dp(4))
        })
        note(if (saved.requiresRestart(active)) "上次修改已保存，重启百度输入法后生效。"
            else "开启开关即可禁用对应功能。除桌面图标外，保存后请重启百度输入法。")
        heading("剪贴板与常用语")
        note("填正整数，留空恢复原设置。常用语每条最多 32767 字。表情可能占多个字符。")
        val fields = Limit.entries.associateWith { field ->
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            val input = EditText(context).apply {
                id = View.generateViewId()
                inputType = InputType.TYPE_CLASS_NUMBER
                isSingleLine = true
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
                    if (field == Limit.PHRASE_COUNT) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
                textSize = 15f
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                hint = field.hint
                saved.limit(field)?.let { setText(String.format(java.util.Locale.ROOT, "%d", it)) }
            }
            row.addView(TextView(context).apply {
                text = field.label
                textSize = 15f
                labelFor = input.id
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(input, LinearLayout.LayoutParams(dp(116), LinearLayout.LayoutParams.WRAP_CONTENT))
            panel.addView(row)
            input
        }
        note("仅限本地。新剪贴记录超长会截短，条数控制可见历史。云同步仍限 300 条、每条 7000 字，确认同步可能移除超限内容。")
        val switches = mutableMapOf<Feature, Switch>()
        for (feature in Feature.entries) {
            feature.section?.let(::heading)
            val item = Switch(context).apply {
                text = feature.label
                textSize = 16f
                minHeight = dp(48)
                switchPadding = dp(8)
                if (feature.parent != null) setPaddingRelative(dp(20), 0, 0, 0)
                isChecked = feature in saved.selected
            }
            switches[feature] = item
            panel.addView(item, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            if (feature == Feature.REWARDS_NOTICE) {
                note("禁用推送可能漏收消息。禁用叫早会影响已安排的提醒。词库备份提醒、剪贴板和下载进度保留。")
            }
            if (feature == Feature.BLOCK_UPDATES) note("只禁止应用内升级。词库和皮肤仍可更新。")
        }
        for ((feature, toggle) in switches) {
            val children = switches.filterKeys { it.parent == feature }.values
            if (children.isEmpty()) continue
            children.forEach { it.isEnabled = toggle.isChecked }
            toggle.setOnCheckedChangeListener { _, checked -> children.forEach { it.isEnabled = checked } }
        }
        note("图标保存后立即切换。可从键盘的更多设置进入此页恢复。停用或卸载模块前请先取消隐藏，否则图标会保持隐藏。")
        val dialog = builder.setTitle(MENU_TITLE)
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val values = mutableMapOf<Limit, Int>()
            for ((field, input) in fields) {
                try {
                    field.parse(input.text.toString())?.let { values[field] = it }
                } catch (_: IllegalArgumentException) {
                    input.requestFocus()
                    input.error = "请留空或输入 1 至 ${field.maximum} 的整数"
                    return@setOnClickListener
                }
            }
            val next = Options(switches.filterValues { it.isChecked }.keys, values)
            val success = guarded("save settings") {
                val editor = prefs.edit()
                for (field in Limit.entries) {
                    val value = next.limit(field)
                    if (value == null) editor.remove(field.key) else editor.putInt(field.key, value)
                }
                for (feature in Feature.entries) {
                    if (feature != Feature.HIDE_LAUNCHER) editor.putBoolean(feature.key, feature in next.selected)
                }
                val hide = next.removes(Feature.HIDE_LAUNCHER)
                if (hide != saved.removes(Feature.HIDE_LAUNCHER)) launcher.change(hide, editor)
                editor.apply()
            } != null
            if (success) dialog.dismiss()
            val message = when {
                !success -> "保存失败，请检查桌面图标状态后重试"
                next.requiresRestart(active) -> "已保存，请重启百度输入法"
                else -> "当前设置已生效"
            }
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }
}
