package dev.hgnk.bimeenhanced

import android.graphics.Color
import android.text.Editable
import android.view.View
import android.widget.EditText
import android.widget.TextView
import io.github.libxposed.api.XposedInterface.Chain

/** The notification panel uses separate list and row views from the keyboard. */
internal class FrontClipboardHooks(private val hooks: HostHooks, private val options: Options) {
    fun count(max: Int) {
        val panel = "ime.front.ClipboardPanelListView"
        val label = hooks.type(panel).getDeclaredField("d").apply { isAccessible = true }
        hooks.bind(panel, "h", Void.TYPE, List::class.java) { call ->
            val items = call.getArg(0) as? List<*> ?: return@bind call.proceed()
            val visible = options.visibleClips(items)
            val result = if (visible === items) call.proceed() else call.proceed(arrayOf(visible))
            guarded("notification clipboard title") {
                val title = label.get(call.thisObject) as TextView
                title.text = title.context.getString(CLIPBOARD_WITH_COUNT, visible.size, max)
            }
            result
        }
    }

    fun editor(max: Int, localCopy: (Chain) -> Any?) {
        val holder = "ime.front.ClipExpandableListView\$ViewHolder"
        val type = hooks.type(holder)
        val body = type.getDeclaredField("f").apply { isAccessible = true }
        hooks.bind(holder, "onClick", Void.TYPE, View::class.java) { call ->
            if ((call.getArg(0) as? View)?.id != CONTENT_FINISH) return@bind call.proceed()
            val input = guarded("notification clipboard body") { body.get(call.thisObject) as? EditText }
                ?: return@bind call.proceed()
            val length = input.length()
            when {
                length > max -> {
                    warn(input, max)
                    null
                }
                length > 7000 -> localCopy(call)
                else -> call.proceed()
            }
        }

        val watcher = "ime.front.ClipExpandableListView\$ClipExpandableAdapter\$3"
        val row = hooks.type(watcher).getDeclaredField("a").apply { isAccessible = true }
        val counter = type.getDeclaredField("q").apply { isAccessible = true }
        hooks.bind(watcher, "afterTextChanged", Void.TYPE, Editable::class.java) { call ->
            val result = call.proceed()
            guarded("notification clipboard length") {
                val count = (call.getArg(0) as Editable).length
                val label = counter.get(row.get(call.thisObject)) as TextView
                label.setTextColor(if (count > max) Color.rgb(228, 92, 84) else Color.rgb(162, 165, 170))
                label.text = String.format(java.util.Locale.ROOT, "%d/%d", count, max)
            }
            result
        }
    }

    private companion object {
        const val CONTENT_FINISH = 0x7f0a037e // id/btn_content_finish, version 1208
        const val CLIPBOARD_WITH_COUNT = 0x7f1203e2 // string/clipboard_with_count
    }
}
