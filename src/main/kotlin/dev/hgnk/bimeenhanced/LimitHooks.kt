package dev.hgnk.bimeenhanced

import android.content.DialogInterface
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableStringBuilder
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.api.XposedInterface.Chain

/** Only explicitly configured limits install hooks, in the main IME process. */
internal class LimitHooks(private val hooks: HostHooks, private val options: Options) {
    fun install() {
        val front = FrontClipboardHooks(hooks, options)
        options.limit(Limit.CLIP_COUNT)?.let { max ->
            hooks.bind("clipboard.config.ClipboardConfig", "c", Integer.TYPE) { max }
            guarded("notification clipboard count") { front.count(max) }
            guarded("clipboard count label") {
                val owner = "clipboard.panel.view.ClipboardSubTabView"
                val label = hooks.type(owner).getDeclaredField("b").apply { isAccessible = true }
                hooks.bind(owner, "setCount", Void.TYPE, Integer.TYPE) { chain ->
                    val result = chain.proceed()
                    guarded("clipboard tab") {
                        showCount(label.get(chain.thisObject) as TextView, chain.getArg(0) as Int, max)
                    }
                    result
                }
            }
        }
        options.limit(Limit.CLIP_LENGTH)?.let { max ->
            guarded("clipboard history") { history(max) }
            guarded("clipboard editor") { clipboardEditor(max) }
            guarded("notification clipboard editor") { front.editor(max, ::localCopy) }
        }
        options.limit(Limit.PHRASE_COUNT)?.let { guarded("phrase count") { phraseCount() } }
        options.limit(Limit.PHRASE_LENGTH)?.let { max ->
            guarded("phrase editor") { phraseEditor(max) }
        }
    }

    private val copying = ThreadLocal<Boolean>()

    private fun localCopy(call: Chain): Any? {
        val outer = copying.get()
        copying.set(true)
        try {
            return call.proceed()
        } finally {
            if (outer == null) copying.remove() else copying.set(outer)
        }
    }

    private fun history(max: Int) {
        // Only this stack uses the sync preference to shorten the local copy.
        // Do not modify sync preferences or suppress warnings on the upload path.
        if (max > CLIP_DEFAULT) {
            hooks.bind("clipboard.manager.BDClipboardManager\$startProcess\$1", "invokeSuspend",
                Any::class.java, Any::class.java) { localCopy(it) }
            hooks.bind("sync.clipboard.ClipboardSyncHelper", "c", java.lang.Boolean.TYPE,
                static = true) {
                if (copying.get() != true) return@bind it.proceed()
                copying.remove()
                false
            }
        }
        hooks.bind("clipboard.datamanager.clipboard.ClipboardDataManagerImpl", "Pl",
            hooks.type("clipboard.datamanager.clipboard.dto.ClipboardItemDTO"),
            String::class.java, java.lang.Boolean.TYPE) { call ->
            val text = call.getArg(0) as? String ?: return@bind call.proceed()
            val local = options.historyText(text)
            when {
                local === text -> call.proceed()
                local.isEmpty() -> null // No room for a complete first character.
                else -> call.proceed(arrayOf(local, call.getArg(1)))
            }
        }
    }

    private fun phraseCount() {
        // Same per-group count query as LimitedStrategy's synchronous coroutine.
        val repo = hooks.type("cocomodule.lazy.LazyDBRepository")
        val resolve = hooks.type("com.baidu.coco.Coco").getDeclaredMethod("b", Class::class.java)
        val count = repo.getMethod("Ib", Integer.TYPE)
        hooks.bind("inspirationcorpus.common.LimitedStrategy", "c", java.lang.Boolean.TYPE,
            Integer.TYPE, static = true) { call ->
            guarded("group size") {
                val current = count.invoke(resolve.invoke(null, repo), call.getArg(0)) as Long
                options.phraseFull(current)
            } ?: call.proceed()
        }
    }

    private fun clipboardEditor(max: Int) {
        hooks.bind(CLIP_EDITOR, "onCreate", Void.TYPE, Bundle::class.java) {
            loadEditor(it, CLIP_DEFAULT, max)
        }
        hooks.bind(CLIP_EDITOR, "c", Void.TYPE, TextView::class.java, Integer.TYPE, static = true) {
            showCount(it.getArg(0) as TextView, it.getArg(1) as Int, max)
            null
        }
        val listener = "com.baidu.o4"
        val owner = hooks.type(listener).getDeclaredField("b").apply { isAccessible = true }
        val activity = hooks.type(CLIP_EDITOR)
        val body = activity.getDeclaredField("e").apply { isAccessible = true }
        val getText = EditText::class.java.getDeclaredMethod("getText")
        check(getText.returnType == Editable::class.java)
        hooks.bind(listener, "onClick", Void.TYPE, DialogInterface::class.java, Integer.TYPE) { call ->
            val input = guarded("clipboard editor body") {
                val target = owner.get(call.thisObject)
                if (activity.isInstance(target)) body.get(target) as? EditText else null
            } ?: return@bind call.proceed()
            val text = input.text
            if (options.exceeds(Limit.CLIP_LENGTH, text.length)) {
                warn(input, max)
                return@bind null
            }
            if (text.length <= CLIP_DEFAULT || text.isBlank()) return@bind call.proceed()

            // Only the first read validates blank/7000. Both save branches read the
            // complete editable again. Keep all of the host's normal persistence logic.
            var validation = true
            hooks.during(call, getText) { read ->
                if (validation && read.thisObject === input) {
                    validation = false
                    SpannableStringBuilder("1")
                } else read.proceed()
            }
        }
    }

    private fun phraseEditor(max: Int) {
        val shop = "inspiration_corpus.shop.ui.corpusedit.addcorpus.ShopAddLazyCorpusActivity"
        hooks.bind(shop, "onCreate", Void.TYPE, Bundle::class.java) { call ->
            guarded("phrase add limit") {
                hooks.type(shop).getDeclaredField("u").apply {
                    isAccessible = true
                    setShort(call.thisObject, max.toShort())
                }
            }
            call.proceed()
        }
        val activity = hooks.type(PHRASE_EDITOR)
        val model = hooks.type("cocomodule.lazy.LazyContent")
        hooks.bind(PHRASE_EDITOR, "access\$buildContent", Void.TYPE,
            activity, java.lang.Boolean.TYPE, model, static = true) {
            loadEditor(it, PHRASE_DEFAULT, max)
        }
        hooks.bind(PHRASE_EDITOR, "c", Void.TYPE, TextView::class.java, Integer.TYPE,
            Integer.TYPE, static = true) { call ->
            if (call.getArg(2) != PHRASE_DEFAULT) return@bind call.proceed()
            showCount(call.getArg(0) as TextView, call.getArg(1) as Int, max)
            null
        }
        PhraseSave(hooks, options, activity, model).install(max)
    }

    private val filters by lazy {
        TextView::class.java.getDeclaredMethod("setFilters", Array<InputFilter>::class.java)
    }

    private fun loadEditor(call: Chain, original: Int, max: Int): Any? {
        // Load the whole existing record first, then limit new edits. Tags, titles
        // and input codes have different filters and must stay untouched.
        var loading = true
        val length = InputFilter.LengthFilter(max)
        val filter = InputFilter { source, start, end, dest, from, to ->
            if (loading) null else length.filter(source, start, end, dest, from, to)
        }
        try {
            return hooks.during(call, filters) { nested ->
                val list = nested.getArg(0) as? Array<*>
                val limit = list?.singleOrNull() as? InputFilter.LengthFilter
                if (nested.thisObject is EditText && limit?.max == original) {
                    nested.proceed(arrayOf(arrayOf(filter)))
                } else nested.proceed()
            }
        } finally {
            loading = false
        }
    }

    private companion object {
        const val CLIP_EDITOR = "clipboard.panel.view.EditClipboardItemActivity"
        const val PHRASE_EDITOR = "lazycorpus.panel.lazy.EditLazyContentActivity"
        const val CLIP_DEFAULT = 7000
        const val PHRASE_DEFAULT = 3000

        fun showCount(label: TextView, current: Int, max: Int) {
            label.text = String.format(java.util.Locale.ROOT, "%d/%d", current, max)
        }
    }
}

internal fun warn(input: EditText, max: Int) {
    input.requestFocus()
    Toast.makeText(input.context, "最多 $max 字，请缩短后再保存", Toast.LENGTH_SHORT).show()
}
