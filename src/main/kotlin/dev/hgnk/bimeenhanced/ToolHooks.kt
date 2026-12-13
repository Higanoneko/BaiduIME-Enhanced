package dev.hgnk.bimeenhanced

import android.app.Activity
import android.content.Context
import android.net.Uri

internal class ToolHooks(private val hooks: HostHooks, private val options: Options) {
    private fun blockRoutes(vararg handlers: String) {
        for (handler in handlers) {
            hooks.skip("business.imescheme.handlers.$handler", "b", Activity::class.java)
        }
    }

    fun install() {
        if (options.removes(Feature.AI_SEARCH)) {
            hooks.deny("ime.scene.aisearch.SceneAISearch", "a")
            guarded("AI search triggers") {
                hooks.skip("ime.scene.aisearch.AISearchHandlerImpl", "b",
                    hooks.type("imeaisearch.api.TriggerWordInfo"))
            }
            hooks.skip("ime.cand.util.OpenAISearch", "b", Uri::class.java)
            hooks.skip("imeaisearch.impl.AISearchModuleImpl", "g3", String::class.java)
            hooks.skip("imeaisearch.impl.AISearchModuleImpl", "sc")
        }
        if (options.removes(Feature.CHAT)) {
            blockRoutes("OpenPlatoChatHandlerFactory\$createHandler\$1")
            val manager = "platochat.impl.PlatoChatManager"
            hooks.deny(manager, "k", static = true) // PLATO_ROBOT_ENTRANCE_SWITCH
            hooks.skip(manager, "n", static = true) // IM client initialization
            hooks.skip(manager, "t", static = true) // connectivity callback
            hooks.skip(manager, "m") // local connection broadcast registration
            hooks.skip(manager, "q", static = true) // IM executor
        }
        if (options.removes(Feature.AI_FONT)) {
            blockRoutes("OpenAIFontHandlerFactory\$Handler")
            hooks.skip("aifont.notification.NotificationLifecycleImpl", "d")
            hooks.skip("cocomodule.font.FontModule", "Qj", Integer.TYPE)
        }
        if (options.removes(Feature.CURSOR)) {
            blockRoutes("OpenCursorMateHandlerFactory\$Handler", "OpenMyCursorMateHandlerFactory\$Handler")
        }
        if (options.removes(Feature.OCR)) blockRoutes("OpenOCRHandlerFactory\$Handler")
        if (options.removes(Feature.MEETING)) {
            blockRoutes("OpenVoiceMeetingHandlerFactory\$Handler")
            hooks.skip("meeting.poll.PollingTask", "b")
        }
        if (options.removes(Feature.GAMES)) {
            blockRoutes("CmGameHandlerFactory\$Handler", "OpenCSJGameHandlerFactory\$Handler",
                "OpenGameCenterFactory\$Handler")
        }
        if (options.removes(Feature.HOUSEKEEPING)) {
            blockRoutes("OpenHouseKeepingChannelFactory\$createHandler\$1")
        }
        if (options.removes(Feature.DRAMA)) {
            val service = "service_distrubute.imp.DramaServiceImp"
            hooks.skip(service, "Cl", Activity::class.java, String::class.java)
            hooks.skip(service, "Dl", Activity::class.java)
            guarded("drama preview") {
                hooks.skip(service, "u9", Context::class.java,
                    hooks.type("imeshopfeed.impl.ui.viewholder.DramaHolderDelegate\$load\$1"))
            }
        }
        if (options.removes(Feature.REWARDS)) {
            blockRoutes("OpenPointWallHandlerFactory\$createHandler\$1")
            hooks.emptyLoaders(
                "rewardvideo.imp.RewardAdLoader_RewardVideoAdComponent",
                "pointswall.api.AdxAdLoader_AdxAdLoaderComponent"
            )
            guarded("reward player") { preventRewardPlayback() }
            hooks.skip("pointswall.impl.PointWallServiceImp", "m1", Context::class.java, String::class.java)
            hooks.skip("pointswall.impl.PointWallServiceImp", "xg", Context::class.java,
                String::class.java, java.lang.Boolean.TYPE)
            guarded("reward prompt") {
                // Use the original unavailable result. Never signal a completed video or award.
                hooks.deny("rewardvideo.imp.RewardServiceImp", "Gi", Integer.TYPE, String::class.java,
                    java.lang.Boolean.TYPE, hooks.type("com.baidu.j20"),
                    hooks.type("com.baidu.k20"), hooks.type("com.baidu.k20"))
            }
        }
    }

    private fun preventRewardPlayback() {
        val callback = hooks.type("kotlin.jvm.functions.Function3")
        val listener = hooks.type("rewardvideo.imp.RewardServiceImp\$showRewardVideo\$2")
        val constructor = listener.getDeclaredConstructor(callback).apply { isAccessible = true }
        val close = listener.getMethod("onAdClose").apply { isAccessible = true }
        val string = String::class.java
        hooks.bind("rewardvideo.imp.RewardServiceImp", "x9", Void.TYPE,
            Integer.TYPE, string, string, string, Integer.TYPE, Integer.TYPE, callback) { chain ->
            // Same result as key_reward_ad_on=false, with no playback or credit.
            chain.getArg(6)?.let { close.invoke(constructor.newInstance(it)) }
            null
        }
    }
}
