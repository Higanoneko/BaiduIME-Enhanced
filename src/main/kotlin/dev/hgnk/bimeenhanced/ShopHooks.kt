package dev.hgnk.bimeenhanced

import android.util.Log
import android.view.View

internal class ShopHooks(private val hooks: HostHooks, private val options: Options) {
    fun install() {
        if (options.removes(Feature.ADS)) {
            // These four methods subscribe only to the floating VIP and activity banners.
            hooks.skip("imeshopfeed.impl.ui.ImeShopFeedFragment", "I0")
            hooks.skip("shop.font.ui.home.FontShopFragment", "D0")
            hooks.skip("shop.ui.emotion.EmotionShopFragment", "D0")
            hooks.skip("shop.ui.skin.SkinShopFragment", "D0")
        }
        if (options.removes(Feature.REWARDS)) guarded("points icon") {
            // Don't start the coroutine that fetches the icon, animation and offer link.
            hooks.bind("newsearch.SearchAppBarLayout", "i", Void.TYPE,
                hooks.type("com.airbnb.lottie.LottieAnimationView"), java.lang.Boolean.TYPE) { chain ->
                (chain.getArg(0) as? View)?.visibility = View.GONE
                null
            }
        }
        guarded("home feed") {
            // An unrecognized card is omitted by the host before it creates the view holder.
            val bean = hooks.type("imeshopfeed.impl.beans.FeedItemBean")
            guarded("feed groups") { filterGroups(bean) }
            for (kind in listOf("Banner", "ExternalAd", "DouYinGame", "DouYinDrama", "DouYinVideo")) {
                if (options.blocksFeedCard(kind)) {
                    hooks.deny("imeshopfeed.impl.converter." + kind + "CardFeedItemVOConverter", "a", bean)
                }
            }
        }
        if (options.hideCiyu || options.removes(Feature.REWARDS) || options.removes(Feature.ADS)) {
            guarded("personal center") { PersonalPage(hooks, options).install() }
        }
        if (options.removes(Feature.ADS) || options.removes(Feature.AI_FONT)) {
            guarded("shop cards") { filterShopCards() }
        }
    }

    private fun filterGroups(bean: Class<*>) {
        val group = bean.getDeclaredMethod("f")
        val title = group.returnType.getDeclaredMethod("g")
        val route = group.returnType.getDeclaredMethod("c")
        val entries = group.returnType.getDeclaredMethod("b")
        val cursor = hooks.type("imeshopfeed.impl.beans.FeedContentGroupCardItemBean").getDeclaredMethod("a")
        hooks.bind("imeshopfeed.impl.converter.ContentGroupCardFeedItemVOConverter", "a",
            java.lang.Boolean.TYPE, bean) { chain ->
            val accepted = chain.proceed() as Boolean
            if (!accepted) return@bind false
            val hidden = guarded("feed group") {
                val card = group.invoke(chain.getArg(0)) ?: return@guarded false
                val items = entries.invoke(card) as? List<*>
                val cursorGroup = !items.isNullOrEmpty() && items.all { cursor.invoke(it) != null }
                options.blocksFeedGroup(title.invoke(card) as? String, destination(route.invoke(card)), cursorGroup)
            }
            hidden != true
        }
    }

    private fun filterShopCards() {
        val prefix = "shopbase.repository.model."
        val model = hooks.type(prefix + "DynamicDetailModuleModel")
        val type = model.getDeclaredMethod("getModuleType")
        val getItems = model.getDeclaredMethod("getItems")
        val data = hooks.type(prefix + "DynamicItemModel").getDeclaredMethod("getItemData")
        val resourceType = data.returnType.getDeclaredMethod("getResourceType")

        // copy$default takes the receiver, 17 properties, a default mask and a marker.
        // Change only property 16 (items) on mixed rows, leaving cached models untouched.
        val copy = model.declaredMethods.single {
            it.name == "copy\$default" && it.parameterCount == 20 && it.returnType == model &&
                it.parameterTypes[16] == List::class.java
        }.apply { isAccessible = true }
        hooks.bind("shopbase.dynamic.DynamicViewModel", "q", List::class.java,
            List::class.java) { chain ->
            val source = chain.getArg(0) as? List<*>
            val filtered = guarded("shop rows") {
                if (source.isNullOrEmpty() || !source.all(model::isInstance)) return@guarded null
                var changed = false
                val rows = ArrayList<Any?>(source.size)
                for (row in source) {
                    if (options.blocksShopRow((type.invoke(row) as? Enum<*>)?.name)) {
                        changed = true
                        continue
                    }
                    val items = getItems.invoke(row) as? List<*>
                    if (items.isNullOrEmpty() || !options.removes(Feature.ADS)) {
                        rows.add(row)
                        continue
                    }
                    val clean = items.filterNot { item ->
                        val info = data.invoke(item)
                        info != null && options.blocksShopItem(resourceType.invoke(info) as? String)
                    }
                    if (clean.size == items.size) {
                        rows.add(row)
                    } else {
                        changed = true
                        if (clean.isNotEmpty()) {
                            val args = arrayOfNulls<Any>(20)
                            args[0] = row
                            for (index in 11..15) args[index] = 0
                            args[16] = clean
                            args[18] = (1 shl 15).inv()
                            rows.add(copy.invoke(null, *args))
                        }
                    }
                }
                rows.takeIf { changed }
            }
            if (filtered == null) chain.proceed() else {
                Log.d(TAG, "Filtered shop cards")
                chain.proceed(arrayOf(filtered))
            }
        }
    }
}
