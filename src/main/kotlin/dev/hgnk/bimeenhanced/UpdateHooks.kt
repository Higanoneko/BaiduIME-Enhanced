package dev.hgnk.bimeenhanced

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** App-package updates only. The common scheduler also serves dictionaries and models. */
internal object UpdateHooks {
    fun install(hooks: HostHooks, options: Options) {
        // The "soft" configuration consumer is removed by Options.blocksUpdate.
        hooks.skip("noti.SoftNotification", "b")
        hooks.deny("noti.ForceUpdateManager", "e", static = true)
        hooks.skip("network.CheckWareReq", "a")
        hooks.skip("network.function.DownloadIme", "b", String::class.java)
        for (method in listOf("s", "t", "u")) {
            hooks.skip("installer.PatchUpdateSoftInstaller", method)
        }
        hooks.bind("ImeUpdateActivity", "onCreate", Void.TYPE, Bundle::class.java) { chain ->
            val activity = chain.thisObject as Activity
            val blocked = guarded("installer type") {
                val original = activity.intent ?: return@guarded false
                if (!options.blocksInstaller(original.getByteExtra("type", 0).toInt())) return@guarded false
                // Type 16 is an empty branch of this version's switch. Let the Activity call
                // through to super.onCreate without opening the APK installer or prompting.
                activity.intent = Intent().putExtra("type", 16.toByte())
                true
            }
            val result = chain.proceed()
            if (blocked == true) activity.finish()
            result
        }
    }
}
