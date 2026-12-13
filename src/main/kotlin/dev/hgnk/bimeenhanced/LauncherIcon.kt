package dev.hgnk.bimeenhanced

import android.content.ComponentName
import android.content.SharedPreferences
import android.content.pm.PackageManager

/** Change only Baidu's dedicated MAIN/LAUNCHER component, from inside the host process. */
internal class LauncherIcon(private val pm: PackageManager, private val prefs: SharedPreferences) {
    private val component = ComponentName(HOST, "$HOST.ImeLauncherActivity")
    private val originalKey = "launcher_previous_state"

    fun hidden(): Boolean = pm.getComponentEnabledSetting(component) ==
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun change(hide: Boolean, editor: SharedPreferences.Editor) {
        val current = pm.getComponentEnabledSetting(component)
        val default = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val disabled = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        if ((current == disabled) == hide) return
        val target = if (hide) {
            check(current == default || current == enabled)
            editor.putInt(originalKey, current)
            disabled
        } else {
            editor.remove(originalKey)
            if (prefs.getInt(originalKey, default) == enabled) enabled else default
        }
        pm.setComponentEnabledSetting(component, target, PackageManager.DONT_KILL_APP)
        check(pm.getComponentEnabledSetting(component) == target)
    }
}
