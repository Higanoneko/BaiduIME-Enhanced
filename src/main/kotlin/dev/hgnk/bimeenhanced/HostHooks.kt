package dev.hgnk.bimeenhanced

import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Modifier

/** Limit error handling to module code. Exceptions from the IME must never trigger a retry. */
internal inline fun <T> guarded(area: String, block: () -> T): T? = try {
    block()
} catch (failure: Exception) {
    Log.w(TAG, "$area unavailable (${failure.javaClass.simpleName})")
    null
} catch (failure: LinkageError) {
    Log.w(TAG, "$area unavailable (${failure.javaClass.simpleName})")
    null
}

internal class HostHooks(private val api: XposedInterface, private val loader: ClassLoader) {
    var installed = 0
        private set
    var skipped = 0
        private set

    fun type(name: String): Class<*> = loader.loadClass(
        if (name.startsWith("com.") || name.startsWith("android.") ||
            name.startsWith("kotlin.") || name.startsWith("kotlinx.")) name
        else "$HOST.$name"
    )

    // Framework methods are shared by unrelated views. Hook only while the calling
    // editor is on the stack, on its own thread, and always detach on an exception.
    fun during(
        call: XposedInterface.Chain,
        method: java.lang.reflect.Method,
        hooker: Hooker
    ): Any? {
        val thread = Thread.currentThread()
        val handle = guarded("temporary ${method.name}") {
            api.hook(method).intercept { nested ->
                if (Thread.currentThread() === thread) hooker.intercept(nested) else nested.proceed()
            }
        }
        try {
            return call.proceed()
        } finally {
            if (handle != null) guarded("detach ${method.name}") { handle.unhook() }
        }
    }

    fun skip(owner: String, name: String, vararg args: Class<*>, static: Boolean = false) =
        bind(owner, name, Void.TYPE, *args, static = static) { null }

    fun deny(owner: String, name: String, vararg args: Class<*>, static: Boolean = false) =
        bind(owner, name, java.lang.Boolean.TYPE, *args, static = static) { false }

    // These generated providers normally instantiate SDK loaders into a new ArrayList.
    // AdRequest handles an empty list via its existing no-loaders callback.
    fun emptyLoaders(vararg providers: String) {
        for (name in providers) {
            bind(name + "_ListProvider", "get", Any::class.java) { ArrayList<Any>() }
        }
    }

    fun bind(
        owner: String,
        name: String,
        returns: Class<*>,
        vararg parameters: Class<*>,
        static: Boolean = false,
        hooker: Hooker
    ) {
        val installedHook = guarded("$owner.$name") {
            val clazz = type(owner)
            val method = clazz.getDeclaredMethod(name, *parameters)
            check(method.returnType == returns && Modifier.isStatic(method.modifiers) == static)
            api.hook(method).intercept(hooker)
        }
        if (installedHook != null) installed++ else skipped++
    }
}
