package dev.hgnk.bimeenhanced

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.util.Log
import org.json.JSONObject

internal fun destination(value: Any?): String? {
    val raw = value as? String ?: return null
    if (!raw.startsWith("{")) return raw
    return try {
        JSONObject(raw).optString("client_url")
    } catch (_: org.json.JSONException) {
        null
    }
}

internal class FeatureHooks(private val hooks: HostHooks, private val options: Options) {
    fun install() {
        guarded("IME lifecycle registry") { pruneObservers() }
        guarded("background updates") { installUpdateFilter() }
        if (options.removes(Feature.BLOCK_UPDATES)) guarded("application updates") {
            UpdateHooks.install(hooks, options)
        }
        val background = BackgroundHooks(hooks)
        if (options.removes(Feature.PRIVACY)) guarded("privacy") { background.privacy() }
        if (options.removes(Feature.ADS)) guarded("ads") { background.ads() }
        guarded("optional tools") { ToolHooks(hooks, options).install() }
        ShopHooks(hooks, options).install()
        if (options.hideCiyu) guarded("community") { CommunityHooks(hooks, options).install() }
        if (options.hideWriter) guarded("writer") { installWriter() }
        if (options.removes(Feature.DOUTU)) guarded("emotion panel") { installEmotions() }
        if (options.removes(Feature.ILLUSTRATION)) {
            hooks.bind("ime.aipeitu.domain.model.PeituController", "a", java.lang.Boolean.TYPE, static = true) { false }
        }
        guarded("keyboard menu") { installMenu() }
        guarded("distributed icons") { installDistributedIcons() }
        guarded("home shortcuts") { installShortcuts() }
    }

    // ImeService constructs observers from this list. MultiServiceManager uses the same list
    // on teardown and requires every entry to have a non-null observer. Filter before both.
    private fun pruneObservers() {
        val registry = hooks.type("ImeLifeCycleRegister").getDeclaredField("a")
        registry.isAccessible = true
        val original = registry.get(null) as List<*>
        // The host bundles a separately obfuscated kotlin.Pair. c() is its first component.
        val contract = requireNotNull(original.first()).javaClass.getDeclaredMethod("c")
        val filtered = original.filterNot { entry ->
            options.blocksObserver((contract.invoke(entry) as Class<*>).name)
        }
        val removed = original.size - filtered.size
        if (removed == 0) return
        registry.set(null, filtered)
        check(registry.get(null) === filtered)
        Log.i(TAG, "IME lifecycle registry: removed $removed of ${original.size} observers")
    }

    private fun installUpdateFilter() {
        hooks.bind("noti.impl.NotiCenter", "rl", Void.TYPE, String::class.java,
            hooks.type("noti.api.INotiHandler")) { chain ->
            val key = chain.getArg(0) as? String
            if (options.blocksUpdate(key, chain.getArg(1)?.javaClass?.name)) {
                // Only fixed, verified task keys are logged. No input or network data.
                Log.d(TAG, "Skipped update registration: $key")
                null
            } else chain.proceed()
        }
    }

    private fun installWriter() {
        for (scene in listOf("SceneAICardHint", "SceneAILove", "SceneAILoveMasterKeyScene", "SceneAIWish")) {
            hooks.deny("ime.scene.sub.$scene", "a")
        }
        // pref_ai_chat uses pref_key_smart_cloud_word as its master switch.
        hooks.bind("aicard.impl.AICardImpl", "id", java.lang.Boolean.TYPE) { false }
        for (method in listOf("a", "b")) {
            hooks.bind("ime.scene.AICardSwitchHelperKt", method, java.lang.Boolean.TYPE, static = true) { false }
        }
        hooks.bind("ime.newcore.ImeEnvCallback", "isAllowAiPadAutoOpen",
            java.lang.Boolean.TYPE, Integer.TYPE) { false }
        // This uploader independently checks the original preference, bypassing AICardImpl.
        hooks.bind("aicard.impl.uploader.WenxinDataUploaderKt", "g", Void.TYPE, static = true) { null }
        guarded("writer uploads") {
            val data = hooks.type("aicard.impl.uploader.WenXinData")
            for (method in listOf("h", "i")) {
                hooks.bind("aicard.impl.uploader.WenxinDataUploaderKt", method, Void.TYPE, data,
                    static = true) { null }
            }
        }
        hooks.bind("ime.cand.util.OpenAIWrite", "b", Void.TYPE, Uri::class.java) { null }
        hooks.bind("business.imescheme.handlers.OpenAICreationAggregationFactory\$Handler",
            "b", Void.TYPE, Activity::class.java) { null }

        // Never skip an Activity's super.onCreate. Close a direct launch before its first frame.
        hooks.bind("layout.store.subshop.activity.AIWriteShopActivity", "onCreate",
            Void.TYPE, Bundle::class.java) { chain ->
            val result = chain.proceed()
            guarded("writer page") { (chain.thisObject as Activity).finish() }
            result
        }
    }

    private fun installEmotions() {
        val manager = "emotion.type.EmotionManager"
        val config = hooks.type("emotion.cocomodule.EmotionConfiguration")
        val attributes = config.getDeclaredField("c").apply { isAccessible = true }
        val type = hooks.type("emotion.cocomodule.EmotionAttribute")
            .getDeclaredField("a").apply { isAccessible = true }
        // A previous session can have a saved fighting-images tab. Fall back to Emoji
        // without changing the saved choice or reusing a sticker-specific subcategory.
        hooks.bind(manager, "e", Integer.TYPE, static = true) { chain ->
            val saved = chain.proceed() as Int
            if (options.blocksEmotion(saved)) 0 else saved
        }
        hooks.bind(manager, "d", hooks.type("emotion.type.IEmotionType"), Integer.TYPE) { chain ->
            if (options.blocksEmotion(chain.getArg(0) as Int)) chain.proceed(arrayOf(0))
            else chain.proceed()
        }
        hooks.bind(manager, "j", Void.TYPE, Integer.TYPE, Integer.TYPE, Bundle::class.java) { chain ->
            if (options.blocksEmotion(chain.getArg(0) as Int)) chain.proceed(arrayOf(0, 1, null))
            else chain.proceed()
        }
        // EmotionCand checks membership in the registry. Filter before the factory builds
        // the panel and its data model, leaving local Emoji, kaomoji and favourites intact.
        hooks.bind("emotion.Emotion", "g1", Void.TYPE, config) { chain ->
            guarded("emotion registry") {
                val entries = attributes.get(chain.getArg(0)) as ArrayList<*>
                val disabled = entries.filter { options.blocksEmotion(type.getByte(it).toInt()) }
                if (disabled.isNotEmpty() && disabled.size < entries.size) {
                    entries.removeAll(disabled.toSet())
                    Log.i(TAG, "Excluded ${disabled.size} fighting-image tab(s)")
                }
            }
            chain.proceed()
        }
    }

    private fun installMenu() {
        val function = hooks.type("menutoolapi.data.MenuFunction")
        check(function.isEnum)
        hooks.bind("menutoolimpl.Data", "m", java.lang.Boolean.TYPE,
            function, static = true) { chain ->
            if (options.blocksMenu((chain.getArg(0) as? Enum<*>)?.name)) false else chain.proceed()
        }
        // Also guard clicks on an old icon restored from the IME's layout cache.
        hooks.bind("ime.editor.popupdelegate.logomenu.MenuClickProvider", "j4",
            Void.TYPE, function, java.lang.Boolean.TYPE) { chain ->
            if (options.blocksMenu((chain.getArg(0) as? Enum<*>)?.name)) null else chain.proceed()
        }
    }

    private fun installDistributedIcons() {
        val manager = "ime.logo.distribution.CandDistributeIconManager"
        val icon = hooks.type("menutoolapi.data.IMenuIcon")
        val label = icon.getDeclaredMethod("a")
        val function = icon.getDeclaredMethod("j")
        hooks.bind(manager, "m", List::class.java, hooks.type(manager), List::class.java,
            List::class.java, static = true) { chain ->
            val result = chain.proceed()
            guarded("distributed icon list") {
                (result as? List<*>)?.filterNot { item ->
                    icon.isInstance(item) && (
                        options.blocksMenu((function.invoke(item) as? Enum<*>)?.name) ||
                            options.blocksShortcut(label.invoke(item) as? String, null)
                        )
                }
            } ?: result
        }
    }

    private fun installShortcuts() {
        val bean = hooks.type("imeshopfeed.impl.beans.QuickAccessBean")
        val label = bean.getDeclaredMethod("e")
        val target = bean.getDeclaredMethod("a")
        // This R8-merged Observer also receives unrelated events. Only handle QuickAccessBean lists.
        // Filter before the host calculates the number of rows and submits the list to its adapter.
        hooks.bind("com.baidu.xq", "onChanged", Void.TYPE, Any::class.java) { chain ->
            val source = chain.getArg(0) as? List<*>
            val filtered = guarded("home shortcut list") {
                if (source.isNullOrEmpty() || !source.all(bean::isInstance)) return@guarded null
                source.filterNot { item ->
                    options.blocksShortcut(label.invoke(item) as? String, destination(target.invoke(item)))
                }.takeIf { it.size != source.size }
            }
            if (filtered == null) chain.proceed() else chain.proceed(arrayOf(filtered))
        }
    }
}
