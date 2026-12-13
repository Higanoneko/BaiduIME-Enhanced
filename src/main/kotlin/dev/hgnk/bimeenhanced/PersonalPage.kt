package dev.hgnk.bimeenhanced

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import kotlin.math.roundToInt

/** The personal page is rendered asynchronously by Talos and has no Android IDs below its root.
 * Limit work to the known header row and tab strip. Never edit the renderer's child list. */
internal class PersonalPage(private val hooks: HostHooks, private val options: Options) {
    fun install() {
        hooks.bind("goods.shop.personal.ImePersonalCenterFragment", "onViewCreated",
            Void.TYPE, View::class.java, Bundle::class.java) { chain ->
            val result = chain.proceed()
            guarded("personal page layout") {
                val root = personalContainer(chain.getArg(0) as View, 0x7f0a120a) ?: return@guarded
                val watcher = Watcher(root)
                root.addOnAttachStateChangeListener(watcher)
                if (root.isAttachedToWindow) watcher.onViewAttachedToWindow(root)
            }
            result
        }
    }

    private fun personalContainer(view: View, id: Int): ViewGroup? {
        check(view.resources.getResourceEntryName(id) == "personal_center_container")
        return view.findViewById(id)
    }

    private inner class Watcher(private val root: ViewGroup) :
        View.OnAttachStateChangeListener, ViewTreeObserver.OnGlobalLayoutListener,
        ViewTreeObserver.OnPreDrawListener {
        // Talos can mount the first set of tiles between Android layout passes.
        // Stop checking frames once the header has been mounted.
        override fun onPreDraw(): Boolean {
            onGlobalLayout()
            return true
        }

        override fun onViewAttachedToWindow(v: View) {
            v.viewTreeObserver.addOnGlobalLayoutListener(this)
            v.viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onViewDetachedFromWindow(v: View) {
            v.viewTreeObserver.removeOnGlobalLayoutListener(this)
            v.viewTreeObserver.removeOnPreDrawListener(this)
        }

        override fun onGlobalLayout() {
            if (!root.isShown || root.width == 0) return
            guarded("personal header") {
                val content = root.groupNamed("ReactNestedScrollView", 6)?.group(0) ?: return@guarded
                val header = content.group(0) ?: return@guarded
                val tabs = content.group(1) ?: return@guarded
                if (options.hideCiyu) cleanTabs(tabs)
                val section = header.group(2) ?: return@guarded
                val row = section.group(1) ?: return@guarded
                val labels = (0 until row.childCount).map { row.group(it)?.label() }
                if ("皮肤" !in labels || "字体" !in labels || "更多" !in labels) return@guarded
                root.viewTreeObserver.removeOnPreDrawListener(this)
                options.visiblePersonalTiles(labels)?.let { compact(row, it) }
                if (options.removes(Feature.ADS)) {
                    removeOffer(section.group(0) ?: return@guarded, row, header, tabs)
                }
            }
        }
    }

    private fun compact(row: ViewGroup, keep: List<Int>) {
        val width = row.width
        if (width <= 0) return
        for (index in 0 until row.childCount) {
            val tile = row.getChildAt(index)
            val target = keep.indexOf(index)
            if (target < 0) {
                tile.visibility = View.GONE
            } else {
                val left = (width - tile.width) * target.toFloat() / (keep.size - 1)
                tile.offsetLeftAndRight(left.roundToInt() - tile.left)
            }
        }
    }

    private fun removeOffer(banner: ViewGroup, row: ViewGroup, header: ViewGroup, tabs: ViewGroup) {
        // Keep the member status and the account section. Only collapse an upsell with this CTA.
        if (banner.group(2)?.label() != "会员中心" ||
            banner.group(1)?.label()?.startsWith("开通") != true || banner.height <= 0) return
        banner.visibility = View.GONE
        val target = banner.top
        // Talos reapplies the original bounds asynchronously. Keep the offset across layouts.
        row.translationY = (target - row.top).toFloat()
        val section = row.parent as View
        val top = header.top + section.top + target + row.height
        tabs.translationY = (top - tabs.top).toFloat()
    }

    private fun cleanTabs(tabs: ViewGroup) {
        val strip = tabs.groupNamed("ReactHorizontalScrollView", 4) ?: return
        val row = strip.group(0) ?: return
        val circle = row.group(1) ?: return
        if (row.childCount != 2 || row.group(0)?.group(0)?.group(0)?.label() != "装扮" ||
            circle.group(0)?.group(0)?.label() != "圈子") return
        val pager = (strip.parent as? ViewGroup)?.groupNamed("ReactSwiperView", 1) ?: return
        if (circle.visibility != View.GONE) {
            pager.javaClass.getMethod("setScrollable", java.lang.Boolean.TYPE).invoke(pager, false)
            circle.visibility = View.GONE
        }
    }

    private fun ViewGroup.label(): String? {
        for (index in 0 until childCount) {
            val text = getChildAt(index) as? TextView ?: continue
            if (text.javaClass.simpleName == "ReactTextView") return text.text?.toString()
        }
        return null
    }

    private fun ViewGroup.group(index: Int) = getChildAt(index) as? ViewGroup

    private fun ViewGroup.groupNamed(name: String, depth: Int): ViewGroup? {
        if (depth == 0) return null
        for (index in 0 until childCount) {
            val child = group(index) ?: continue
            if (child.javaClass.simpleName == name) return child
            child.groupNamed(name, depth - 1)?.let { return it }
        }
        return null
    }
}
