package dev.hgnk.bimeenhanced

import android.content.Context
import android.view.View
import android.widget.EditText
import android.widget.Toast

/** The keyboard editor in 1208 checks a literal 3000 inside the save listener. */
internal class PhraseSave(
    private val hooks: HostHooks,
    private val options: Options,
    private val activity: Class<*>,
    private val model: Class<*>
) {
    fun install(max: Int) {
        val name = "lazycorpus.panel.lazy.d"
        val listener = hooks.type(name)
        fun field(key: String) = listener.getDeclaredField(key).apply { isAccessible = true }
        val input = field("b")
        val record = field("a")
        val title = field("c")
        val shortcut = field("d")
        val owner = field("e")
        val adding = field("f")
        val body = model.getDeclaredField("a").apply { isAccessible = true }
        val tag = model.getDeclaredField("e").apply { isAccessible = true }
        val setCode = model.getDeclaredMethod("a", String::class.java).apply { isAccessible = true }

        // Resolve all signatures in the IME's loader, including its Kotlin runtime.
        val job = hooks.type(activity.name + "\$saveLazyContent\$1").getDeclaredConstructor(
            java.lang.Boolean.TYPE, model, Context::class.java, activity,
            hooks.type("kotlin.coroutines.Continuation")
        ).apply { isAccessible = true }
        val launch = hooks.type("kotlinx.coroutines.BuildersKt").getDeclaredMethod(
            "c", hooks.type("kotlinx.coroutines.CoroutineScope"), hooks.type("kotlin.coroutines.CoroutineContext"),
            hooks.type("kotlinx.coroutines.CoroutineStart"), hooks.type("kotlin.jvm.functions.Function2"),
            Integer.TYPE
        ).apply { isAccessible = true }

        hooks.bind(name, "onClick", Void.TYPE, View::class.java) { call ->
            val target = call.thisObject
            val editor = guarded("phrase body") { input.get(target) as EditText }
                ?: return@bind call.proceed()
            val content = editor.text
            if (options.exceeds(Limit.PHRASE_LENGTH, content.length)) {
                warn(editor, max)
                return@bind null
            }
            if (content.length <= 3000 || content.isBlank()) return@bind call.proceed()

            // Reuse the host's save coroutine. It performs the group capacity check,
            // handles duplicate entries, persists the record and closes the dialog.
            val started = guarded("save long phrase") {
                val item = record.get(target)
                val page = owner.get(target)
                body.set(item, content.toString())
                tag.set(item, (title.get(target) as EditText).text.toString())
                setCode.invoke(item, (shortcut.get(target) as EditText).text.toString())
                val work = job.newInstance(adding.getBoolean(target), item, page, page, null)
                launch.invoke(null, page, null, null, work, 3)
            }
            if (started == null) {
                Toast.makeText(editor.context, "无法保存长常用语，请保留原文", Toast.LENGTH_LONG).show()
            }
            null
        }
    }
}
