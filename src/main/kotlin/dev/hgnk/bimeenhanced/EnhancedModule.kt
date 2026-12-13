package dev.hgnk.bimeenhanced

import android.app.Application
import android.os.Build
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

internal const val HOST = "com.baidu.input"
internal const val TAG = "BaiduIME-Enhanced"

class EnhancedModule : XposedModule() {
    private var process = ""

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        process = param.processName
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || param.packageName != HOST) return
        if (process !in setOf(HOST, GUIDE_PROCESS, "$HOST:push", "$HOST:pushservice")) return
        val hooks = HostHooks(this, param.classLoader)
        // At this point the Application's base Context is attached. Read only our own settings.
        hooks.bind("NewImeApplication", "onCreate", Void.TYPE) { chain ->
            guarded("startup") {
                val app = chain.thisObject as Application
                if (supported(app)) {
                    val settings = EnhancedSettings(app)
                    val options = settings.active
                    guarded("notifications") { NotificationHooks(hooks, options).install(process) }
                    if (process == HOST) {
                        settings.install(hooks)
                        if (options.limits.isNotEmpty()) {
                            guarded("local limits") { LimitHooks(hooks, options).install() }
                        }
                        if (options.selected.any { it != Feature.HIDE_LAUNCHER && options.removes(it) }) {
                            FeatureHooks(hooks, options).install()
                        }
                    }
                    Log.i(TAG, "Ready on 13.4.0.13 ($process), ${hooks.installed} hooks, ${hooks.skipped} skipped")
                } else {
                    Log.i(TAG, "Unrecognized Baidu IME build, no changes applied")
                }
            }
            chain.proceed()
        }
    }

    @Suppress("DEPRECATION")
    private fun supported(app: Application): Boolean {
        val info = app.packageManager.getPackageInfo(HOST, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        return info.versionName == "13.4.0.13" && code == 1208L
    }
}
