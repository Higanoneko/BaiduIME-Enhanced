package dev.hgnk.bimeenhanced

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

internal class CommunityHooks(private val hooks: HostHooks, private val options: Options) {
    fun install() {
        // a() reads the preference, c() selects the layout. b() only checks the channel.
        for (method in listOf("a", "c")) {
            hooks.bind("ciyu.CiyuConfig", method, java.lang.Boolean.TYPE, static = true) { false }
        }
        guarded("bottom navigation") { installTabs() }
        hooks.deny("ime.scene.sub.SceneCircle", "a")
        hooks.deny("ime.scene.sub.SceneGoodsMessage", "a")
        // Called at startup, foreground transition and login changes. Stop before the coroutine
        // fans out to the unread count tasks. Leave the shared notification service alone.
        hooks.bind("message.TalosMessageModuleUtil", "a", Void.TYPE, static = true) { null }
        // Stop the toolbar importing community messages cached before the module was enabled.
        hooks.bind("goods.shop.ImeGoodsMessageBarImpl", "Cb", ArrayList::class.java) { ArrayList<Any>() }
        for (handler in listOf("OpenShopGoodsFactory\$Handler", "OpenCircleSquareHandlerFactory\$Handler",
            "OpenInvitedCircleFactory\$createHandler\$1", "OpenMessagePageHandlerFactory\$createHandler\$1")) {
            hooks.bind("business.imescheme.handlers.$handler", "b", Void.TYPE, Activity::class.java) { null }
        }
        guarded("circle requests") { installCircleHooks() }
    }

    private fun installTabs() {
        // Both first launch and recreation copy this map into AppViewManager.f before building
        // pages. Keep tab indices contiguous so the action bar and content holders agree.
        val map = hooks.type("manager.AppViewManager").getDeclaredField("e")
        map.isAccessible = true
        val stock = map.get(null) as IntArray
        val tabs = options.mainTabs(stock)
        check(tabs !== stock)
        map.set(null, tabs)
        check(map.get(null) === tabs)
        hooks.bind("ImeAppMainActivity", "onCreate", Void.TYPE, Bundle::class.java) { chain ->
            guarded("launch tab") { sanitize((chain.thisObject as Activity).intent) }
            chain.proceed()
        }
        hooks.bind("ImeAppMainActivity", "onNewIntent", Void.TYPE, Intent::class.java) { chain ->
            guarded("requested tab") { sanitize(chain.getArg(0) as Intent) }
            chain.proceed()
        }
        hooks.bind("ImeAppMainActivity", "z", Void.TYPE, Integer.TYPE) { chain ->
            val tab = chain.getArg(0) as Int
            val destination = options.destinationTab(tab)
            if (destination == tab) chain.proceed() else chain.proceed(arrayOf(destination))
        }
        hooks.bind("layout.widget.tabactionbar.TabActionBar", "b", Void.TYPE) { chain ->
            val result = chain.proceed()
            guarded("bottom bar") { rebuildBar(chain.thisObject as FrameLayout) }
            result
        }
    }

    private fun sanitize(intent: Intent?) {
        if (intent == null) return
        val id = intent.getIntExtra("index", -1)
        val destination = options.destinationTab(id)
        if (destination != id) intent.putExtra("index", destination)
        intent.removeExtra("need_switch_to_message_tab")
    }

    private fun installCircleHooks() {
        val panel = "circlepanel.CirclePanelModuleImpl"
        hooks.bind(panel, "t6", java.lang.Boolean.TYPE) { false }
        val callback = hooks.type("circlepanel.bpi.ICirclePanelCallback")
        val success = callback.getDeclaredMethod("onSuccess", Any::class.java)
        val fail = callback.getDeclaredMethod("onFail", String::class.java)
        // Complete the login row with "no circles" so its separate enterprise shortcut can render.
        hooks.bind(panel, "f1", Void.TYPE, Context::class.java,
            hooks.type("logo.LogoLoginView\$initLoginView\$2")) { chain ->
            guarded("circle login row") { success.invoke(chain.getArg(1), false) }
            null
        }
        // Resolve pending callbacks through the host's own empty/error path. Some consumers
        // wait for every icon lookup before they display the rest of the keyboard menu.
        fun stopRequest(method: String, vararg parameters: Class<*>) {
            hooks.bind(panel, method, Void.TYPE, *parameters) { chain ->
                guarded("circle callback") { fail.invoke(chain.getArg(parameters.lastIndex), "") }
                null
            }
        }
        for (method in listOf("Bl", "f3")) stopRequest(method, Context::class.java, callback)
        for (method in listOf("Md", "Ri")) {
            stopRequest(method, Long::class.javaObjectType, java.lang.Boolean.TYPE, callback)
        }
        stopRequest("Jf", Context::class.java,
            hooks.type("pocketdocs.impl.entry.MiniAppView\$initRecommendCircleData\$1"))
    }

    // These IDs belong to com.baidu.input, not the module's R class. Verify the host
    // resource names and hierarchy before detaching anything from the original layout.
    private fun ViewGroup.hostChild(id: Int, name: String): ViewGroup {
        check(resources.getResourceEntryName(id) == name)
        val child = requireNotNull(findViewById<ViewGroup>(id))
        check(child.parent === this)
        return child
    }

    private fun rebuildBar(bar: FrameLayout) {
        val container = bar.hostChild(0x7f0a1a8b, "talos_container")
        val buttons = listOf(
            container.hostChild(0x7f0a1efc, "vg_decorate"),
            container.hostChild(0x7f0a1efd, "vg_font"),
            container.hostChild(0x7f0a1f01, "vg_mime")
        )
        val publish = container.hostChild(0x7f0a1f02, "vg_publish")
        val messages = container.hostChild(0x7f0a1f00, "vg_message")
        val badge = (0 until container.childCount).map(container::getChildAt)
            .singleOrNull { it is ImageView && it.id == View.NO_ID }
        val badgeParams = (badge?.layoutParams as? ViewGroup.MarginLayoutParams)?.let { old ->
            FrameLayout.LayoutParams(old.width, old.height, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                leftMargin = old.leftMargin / 2
                topMargin = old.topMargin
            }
        }

        // The stock buttons are all constrained to the publish button. Reuse the original
        // buttons and IDs in a weighted row, leaving the IME to set clicks and selection.
        val row = LinearLayout(bar.context).apply {
            id = container.id
            gravity = Gravity.CENTER_VERTICAL
        }
        publish.setOnClickListener(null)
        messages.removeAllViews()
        container.removeAllViews()
        buttons.forEachIndexed { index, button ->
            val slot = FrameLayout(bar.context)
            slot.addView(button, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
            if (index == 0 && badgeParams != null) slot.addView(badge, badgeParams)
            row.addView(slot, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        bar.removeView(container)
        bar.addView(row, container.layoutParams)
        Log.i(TAG, "Bottom bar: home, fonts, personal")
    }
}
