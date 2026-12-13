package dev.hgnk.bimeenhanced

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Message

internal const val GUIDE_PROCESS = "com.baidu.switchguide"

internal class NotificationHooks(private val hooks: HostHooks, private val options: Options) {
    fun install(process: String) {
        if (!options.removes(Feature.NOTIFICATIONS)) return
        if (process == GUIDE_PROCESS || process == HOST) {
            // HINT_NOTI also carries the first-run and dictionary backup reminders.
            hooks.skip("network.GuideSwitchReq", "a", ByteArray::class.java)
            if (process == GUIDE_PROCESS) {
                hooks.skip("switchguide.GuideService\$2", "handleMessage", Message::class.java)
                hooks.bind("switchguide.GuideService", "onStartCommand", Integer.TYPE,
                    Intent::class.java, Integer.TYPE, Integer.TYPE) { chain ->
                    (chain.thisObject as Service).stopSelf(chain.getArg(2) as Int)
                    Service.START_NOT_STICKY
                }
                return
            }
        }
        if (options.removes(Feature.PUSH)) {
            // Only installed in the selected IME processes. Never inspect notification contents.
            hooks.bind("android.app.NotificationManager", "notify", Void.TYPE, String::class.java,
                Integer.TYPE, Notification::class.java) { chain ->
                if (options.blocksChannel((chain.getArg(2) as? Notification)?.channelId)) null
                else chain.proceed()
            }
            hooks.skip("push.impl.PushImeObserverKt", "a", java.lang.Boolean.TYPE, static = true)
            for (callback in listOf("onNotificationArrived", "onNotificationClicked")) {
                hooks.skip("push.impl.ImePushMessageReceiver", callback, Context::class.java,
                    String::class.java, String::class.java, String::class.java)
            }
        }
        if (process != HOST) return
        hooks.skip("notification.ad.AdNotificationRunner", "a")
        if (options.removes(Feature.ALARMS)) {
            val prefix = "platochat.impl.morningcall"
            for (receiver in listOf("PlatoBootReceiver", "PlatoCallMorningAlarmReceiver")) {
                hooks.skip("$prefix.$receiver", "onReceive", Context::class.java, Intent::class.java)
            }
            hooks.skip("$prefix.PlatoAlarmManager", "d", Context::class.java,
                Integer.TYPE, Integer.TYPE, Integer.TYPE, java.lang.Long.TYPE, java.lang.Long.TYPE,
                Integer.TYPE, String::class.java, static = true)
            hooks.skip("platochat.impl.notification.PlatoMediaNotificationManager", "c", Bitmap::class.java)
        }
        if (options.removes(Feature.REWARDS_NOTICE)) {
            for (getter in listOf("b", "c")) {
                hooks.deny("pointswall.impl.utils.PointWallPreferenceUtils", getter, static = true)
            }
            val flag = java.lang.Boolean.TYPE
            hooks.deny("pointswall.impl.PointWallServiceImp", "L1",
                String::class.java, String::class.java, String::class.java, flag, flag, flag, flag)
        }
    }
}
