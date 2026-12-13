package dev.hgnk.bimeenhanced

import android.app.Activity
import android.content.Context
import org.json.JSONObject

internal class BackgroundHooks(private val hooks: HostHooks) {
    private val string = String::class.java
    private val int = Integer.TYPE

    // Only the eligibility checks of dedicated jobs. The runner is shared with dictionary sync.
    private fun stopJobs(vararg jobs: String) {
        for (job in jobs) hooks.deny("runner.update.factory.${job}CommandFactory", "a")
    }

    fun privacy() {
        stopJobs("StreamStats", "UploadBBMUpdate", "UploadWaterflowUpdate", "UploadKpdata",
            "UploadLianXiangData", "BusinessBLCuidReport", "UploadLogUpdate",
            "UploadLongLogUpdate", "UploadTraceUpdate", "AsAppInstalledUpdate",
            "AsAppGuideUpdate", "AsAppShortCutUpdate")
        val stream = "com.baidu.stats.impl.StreamStats"
        hooks.skip(stream, "h", Any::class.java, string, string, string, string)
        hooks.skip(stream, "i", string, string, string, Map::class.java)
        hooks.skip(stream, "j", string, string, string, LinkedHashMap::class.java)
        hooks.skip(stream, "k", string, string, string, ArrayList::class.java)
        hooks.skip("com.baidu.stats.impl.InstantStreamStats", "n", string, string, string, string)
        hooks.skip("com.baidu.ubc.UBCImpl", "onEvent", string, JSONObject::class.java)
        guarded("analytics uploads") { preventStatsUploads() }
        guarded("activity duration") { preventDurationTracking() }
        hooks.deny("com.baidu.bbm.kpdata.HuaweiKpUtils", "a", static = true)
        hooks.deny("com.baidu.bbm.lianxiang.LXUtils", "a", static = true)
        hooks.skip("com.baidu.bbm.kpdata.KpDataRunnable", "run")
        hooks.skip("com.baidu.bbm.lianxiang.LianXiangCollector", "a", JSONObject::class.java, static = true)

        hooks.deny("ad.impl.AdSwitch", "b", static = true)
        // The panel observer schedules OAID_STATS until this in-memory flag is set.
        // Do not replace the system identifier or touch account/sync settings.
        guarded("OAID task") {
            hooks.type("pub.OaidUtil").getDeclaredField("b").apply {
                isAccessible = true
                setBoolean(null, true)
            }
        }
        // Optional optimization context only. The recognizer still receives its normal parameters.
        hooks.bind("di.aivoice.AiVoiceHostDependencyImpl", "m", string,
            int, int, int, int, int, int) { "" }
    }

    private fun preventStatsUploads() {
        val prefix = "com.baidu.stats.impl."
        val callback = hooks.type("com.baidu.stats.uploader.StatsUploadCallback")
        val onFail = callback.getDeclaredMethod("onFail")
        // Mirror the host's disabled-collection branches, including the completion contract.
        hooks.bind(prefix + "StreamStats", "b", Void.TYPE, callback) { chain ->
            chain.getArg(0)?.let { onFail.invoke(it) }
            null
        }
        hooks.skip(prefix + "StreamStats", "m", java.lang.Boolean.TYPE)
        hooks.skip(prefix + "InstantStats", "d", int, string)
        hooks.skip(prefix + "QueryStats", "c", java.lang.Byte.TYPE, string)
        hooks.skip(prefix + "LongLogStats", "c", int, string, Array<Any>::class.java)
        hooks.skip(prefix + "LongLogStats", "d", java.lang.Boolean.TYPE)
        hooks.deny(prefix + "TraceStats", "c", java.lang.Byte.TYPE, java.lang.Byte.TYPE)
        for (name in listOf("LongLogStats", "QueryStats")) {
            hooks.skip(prefix + name, "b", callback)
        }
    }

    private fun preventDurationTracking() {
        val duration = "duration.impl.DurationStatsImpl"
        for (method in listOf("q3", "z3", "onTurnBackground")) {
            hooks.skip(duration, method, Activity::class.java)
        }
        for (method in listOf("v4", "vc")) {
            hooks.skip(duration, method, int, Activity::class.java)
        }
        val manager = "talos.stats.TalosDurationStatsManager"
        val info = hooks.type("talos.IImeTalosPageInfo")
        hooks.skip(manager, "a", info, java.lang.Long.TYPE, static = true)
        hooks.skip(manager, "d", info, static = true)
        hooks.skip(manager, "e", hooks.type("talos.stats.model.ImeTalosDurationApiModel"), static = true)
    }

    fun ads() {
        stopJobs("AdInfoUpdate")
        hooks.emptyLoaders(
            "ad.impl.drawad.IDrawAdLoader_DrawAdComponent",
            "ad.impl.feed.ExpressBannerLoader_ExpressFeedAdComponent",
            "ad.impl.feed.IExpressFeedLoader_ExpressFeedAdComponent",
            "ad.impl.feed.ISelfRenderFeedLoader_SelfRenderFeedAdComponent",
            "ad.impl.interstitial.InterstitialAdLoader_InterstitialAdComponent",
            "ad.impl.splash.ISplashAdLoader_SplashAdComponent"
        )
        hooks.deny("business.splash.presenter.SplashPresenter", "i", int, int, java.lang.Boolean.TYPE)
        guarded("interstitial completion") {
            val completion = hooks.type("com.baidu.wo")
            val invoke = completion.getDeclaredMethod("invoke", Any::class.java).apply { isAccessible = true }
            hooks.bind("ad.impl.interstitial.InterstitialAdServiceImp", "We", Void.TYPE,
                Activity::class.java, hooks.type("com.baidu.uo"), completion) { chain ->
                // The official no-ad branch calls the last argument with false.
                chain.getArg(2)?.let { invoke.invoke(it, false) }
                null
            }
        }
        hooks.skip("ad.OpenAppDialogManager", "b", Context::class.java, static = true)
        guarded("promotion card") {
            hooks.skip("ad.OpenAppDialogManager", "c", Context::class.java,
                hooks.type("imebusiness.cardad.CardAdInfo"), static = true)
        }
        hooks.skip("imemember.impl.ui.PromotionPassiveDialog", "show")
        guarded("passive promotion") {
            val promo = hooks.type("aicard.impl.energy.ui.PromotionPassivePopupWindow")
            hooks.bind("aicard.impl.base.popview.BasePopupView", "o", Void.TYPE,
                Context::class.java) { chain ->
                if (promo.isInstance(chain.thisObject)) null else chain.proceed()
            }
        }
        hooks.deny("ad.impl.AdSwitch", "a", static = true)
        hooks.skip("imeshopfeed.impl.viewmodel.FeedViewModel", "w")
        hooks.deny("ime.newcore.ImeEnvCallback", "isAllowCloudAdShow")
        hooks.deny("ime.newcore.ImeEnvCallback", "isAllowCloudCampaignShow")
        hooks.deny("ime.scene.sub.SceneTextChainAd", "a")
        val banner = "imebusiness.cardad.panelbanner.PanelBannerManager"
        hooks.skip(banner, "h")
        hooks.skip(banner, "i", string)
        hooks.skip(banner, "j", string)
        guarded("keyboard banner") {
            hooks.skip(banner, "a", hooks.type(banner), hooks.type("imebusiness.cardad.IAdInfo"),
                string, static = true)
        }
    }
}
