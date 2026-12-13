package dev.hgnk.bimeenhanced

import org.junit.Assert.assertEquals
import org.junit.Test

class OptionsTest {
    private val toolbar = listOf(
        "CLICK_INDEX_CLIPBOARD", "CLICK_INDEX_CIYU", "CLICK_INDEX_SUPER_CREATE",
        "CLICK_INDEX_CIYU_NEW", "CLICK_INDEX_SEARCH", "CLICK_INDEX_AI_PEITU",
        "CLICK_INDEX_PRIVATE_MODE_OPEN", "CLICK_INDEX_SETTING", "UNKNOWN"
    )

    @Test fun cleanToolbarKeepsUnrelatedToolsInOrder() {
        assertEquals(
            listOf("CLICK_INDEX_CLIPBOARD",
                "CLICK_INDEX_PRIVATE_MODE_OPEN", "CLICK_INDEX_SETTING", "UNKNOWN"),
            toolbar.filterNot(Options()::blocksMenu)
        )
    }

    @Test fun settingsFollowEachSwitchIndependently() {
        val keys = listOf("pref_key_ai_chat_setting", "pref_key_smart_cloud_word",
            "pref_key_smart_cloud_word_prediction", "pref_key_smart_cloud_recommend",
            "pref_key_smart_cloud_word_re_error", "CIYU_SWITCH", "pref_key_smart_reply", "virtual")
        assertEquals(listOf("CIYU_SWITCH", "pref_key_smart_reply", "virtual"),
            keys.filterNot(Options(setOf(Feature.WRITER))::blocksSetting))
        assertEquals(keys - "CIYU_SWITCH", keys.filterNot(Options(setOf(Feature.COMMUNITY))::blocksSetting))
        assertEquals(keys, keys.filterNot(Options(emptySet())::blocksSetting))
    }

    @Test fun shortcutsMatchTheSpecificLabelOrDestinationOnly() {
        val writerOnly = Options(setOf(Feature.WRITER))
        val ciyuOnly = Options(setOf(Feature.COMMUNITY))
        assertEquals(true, writerOnly.blocksShortcut("智能创作", "openaggregationhome?tab=1"))
        assertEquals(true, writerOnly.blocksShortcut("超会写", null))
        assertEquals(true, ciyuOnly.blocksShortcut("次遇社区", null))
        assertEquals(false, writerOnly.blocksShortcut("次遇", null))
        assertEquals(false, ciyuOnly.blocksShortcut("超会写", "openaiwrite"))
        assertEquals(false, writerOnly.blocksShortcut("皮肤", "openwallpaperlist?name=openaiwrite"))
        assertEquals(false, Options().blocksShortcut("灵感语录", "opencorpusstore"))
        assertEquals(false, Options(emptySet()).blocksShortcut("超会写", "openaggregationhome"))
    }

    @Test fun disabledCommunityDropsItsOwnRoutesAndPreservesOtherDiscoverCards() {
        val enabled = Options(setOf(Feature.WRITER))
        val disabled = Options(setOf(Feature.COMMUNITY))
        for ((title, route) in listOf("发现" to "opengoodsshop?tab=0", "圈子" to "opencirclesquare",
            "次遇崽崽" to null, "我的圈子" to null)) {
            assertEquals(true, disabled.blocksShortcut(title, route))
            assertEquals(false, enabled.blocksShortcut(title, route))
        }
        assertEquals(true, disabled.blocksMenu("CLICK_INDEX_CIRCLE"))
        assertEquals(false, enabled.blocksMenu("CLICK_INDEX_CIRCLE"))
        assertEquals(false, disabled.blocksShortcut("发现", "openwallpaperlist?name=opengoodsshop"))
        assertEquals(false, disabled.blocksShortcut("消息", "openfeedback"))
    }

    @Test fun disabledFeaturesAreRemovedFromTheServiceLifecycleBeforeConstruction() {
        val writer = listOf("com.baidu.input.aicard.IAICard",
            "com.baidu.input.aicreation.api.IAICreationAggregation")
        val community = listOf("com.baidu.input.circlepanel.bpi.CirclePanelModuleInterface",
            "com.baidu.input.goods.shop.lifecycle.IGoodsImeObserver")
        val shared = listOf("com.baidu.input.cocomodule.aicard.IAICard",
            "com.baidu.input.pocketdocs.IPocketDocs", "com.baidu.input.IBaseInput", "unknown")
        val registry = writer + community + shared
        assertEquals(shared, registry.filterNot(Options()::blocksObserver))
        assertEquals(writer + shared, registry.filterNot(Options(setOf(Feature.COMMUNITY))::blocksObserver))
        assertEquals(community + shared, registry.filterNot(Options(setOf(Feature.WRITER))::blocksObserver))
        assertEquals(registry, registry.filterNot(Options(emptySet())::blocksObserver))
    }

    @Test fun onlyTheKnownCommunityOffTabMapIsCompacted() {
        val stock = intArrayOf(0, 5, 9, 4)
        assertEquals(listOf(0, 5, 4), Options().mainTabs(stock).toList())
        assertEquals(listOf(0, 5, 9, 4), stock.toList())
        assertEquals(stock, Options(setOf(Feature.WRITER)).mainTabs(stock))
        val unknown = intArrayOf(0, 42, 9, 4)
        assertEquals(unknown, Options().mainTabs(unknown))
        assertEquals(0, Options().destinationTab(9))
        assertEquals(0, Options().destinationTab(8))
        assertEquals(4, Options().destinationTab(4))
        assertEquals(9, Options(setOf(Feature.WRITER)).destinationTab(9))
    }

    @Test fun onlyVerifiedUpdateHandlersAreExcluded() {
        val writer = "com.baidu.input.aicard.impl.candicon.SuperCreateCandIconTransNotiHandler"
        val messages = "com.baidu.input.goods.shop.network.noticenter.GoodsPanelMessageHandler"
        val all = Options()
        assertEquals(true, all.blocksUpdate("cand_trans_conf", writer))
        assertEquals(true, all.blocksUpdate("ime_gc_panel_push", messages))
        assertEquals(false, Options(setOf(Feature.COMMUNITY)).blocksUpdate("cand_trans_conf", writer))
        assertEquals(false, Options(setOf(Feature.WRITER)).blocksUpdate("ime_gc_panel_push", messages))
        assertEquals(false, all.blocksUpdate("ime_gc_panel_push", "com.baidu.input.noti.notiv3.EmojiHandler"))
        assertEquals(false, all.blocksUpdate("ime_gc_logo_jump_conf", messages))
        assertEquals(false, all.blocksUpdate("ime_image_recommend_prompt",
            "com.baidu.input.aicard.impl.noticenter.ImageCreationPromptConfNotiHandler"))
        assertEquals(false, all.blocksUpdate(null, null))
    }

    @Test fun defaultsAndIndependentNotificationChoices() {
        val standard = Options()
        assertEquals(true, standard.removes(Feature.PUSH))
        assertEquals(true, standard.removes(Feature.ALARMS))
        assertEquals(true, standard.removes(Feature.REWARDS_NOTICE))
        assertEquals(true, standard.removes(Feature.DOUTU))
        assertEquals(false, standard.removes(Feature.OCR))
        assertEquals(false, standard.removes(Feature.MEETING))
        val allowPush = Options(standard.selected - Feature.PUSH)
        assertEquals(false, allowPush.removes(Feature.PUSH))
        assertEquals(true, allowPush.removes(Feature.ALARMS))
        val parentOff = Options(allowPush.selected - Feature.NOTIFICATIONS)
        assertEquals(false, parentOff.removes(Feature.ALARMS))
        assertEquals(true, Feature.ALARMS in parentOff.selected)
        assertEquals(true, parentOff.removes(Feature.CHAT))
    }

    @Test fun toolbarDefaultsKeepInputAndOptionalTools() {
        val menu = listOf("CLIPBOARD", "SEARCH", "AI_PEITU_OPEN", "AI_PEITU", "CARD_SEARCH",
            "MINI_GAME", "HOUSE_KEEPING", "GAME_KEYBOARD_OPEN", "OCR", "MEETING", "VOICE", "EMOJI")
        val visible = listOf("CLIPBOARD", "CARD_SEARCH", "GAME_KEYBOARD_OPEN", "OCR", "MEETING", "VOICE", "EMOJI")
        assertEquals(visible, menu.filterNot { Options().blocksMenu("CLICK_INDEX_$it") })
        val extra = Options(Feature.defaults + Feature.OCR + Feature.MEETING - Feature.ILLUSTRATION)
        assertEquals(true, extra.blocksMenu("CLICK_INDEX_OCR"))
        assertEquals(true, extra.blocksMenu("CLICK_INDEX_MEETING"))
        assertEquals(false, extra.blocksMenu("CLICK_INDEX_AI_PEITU"))
        assertEquals(false, extra.blocksMenu("CLICK_INDEX_VOICE"))
        assertEquals(true, extra.blocksShortcut("看漫剧", null))
        assertEquals(true, extra.blocksShortcut("光标宝宝", null))
        assertEquals(false, extra.blocksShortcut("字体", null))
    }

    @Test fun fightingImagesNeverReplaceNormalEmojiOrKaomoji() {
        val types = (0..6).toList()
        assertEquals(listOf(0, 1, 4, 5, 6), types.filterNot(Options()::blocksEmotion))
        assertEquals(types, types.filterNot(Options(Feature.defaults - Feature.DOUTU)::blocksEmotion))
        assertEquals(false, Options().blocksObserver("com.baidu.input.emotion.cocomodule.IEmotion"))
    }

    @Test fun filteringNeverDisablesSharedInputServicesOrDictionaryUpdates() {
        val services = listOf("imeaisearch.api.IAISearchModule", "push.api.IPush",
            "duration.api.IDurationStats", "cocomodule.input.IBaseInput", "cocomodule.privacy.IPrivacy",
            "cocomodule.core.IInputCore", "ime.voicerecognize.api.IVoiceRecognize", "ocrapi.IOcrApiProvider")
        val allowed = services.filterNot { Options().blocksObserver("com.baidu.input.$it") }
        assertEquals(services.drop(3), allowed)
        val ad = "com.baidu.input.noti.notiv3.AdsHandler"
        assertEquals(true, Options().blocksUpdate("ads", ad))
        assertEquals(false, Options(Feature.defaults - Feature.ADS).blocksUpdate("ads", ad))
        assertEquals(false, Options().blocksUpdate("pushword", "com.baidu.input.noti.notiv3.CellUpdateHandler"))
        assertEquals(false, Options().blocksUpdate("privacy_update", "com.baidu.input.noti.notiv3.PrivacyUpdateHandler"))
        assertEquals(true, Options().blocksUpdate("active_apps", "com.baidu.input.activeapp.impl.ActiveAppHandler"))
        assertEquals(false, Options(emptySet()).blocksUpdate("active_apps", "com.baidu.input.activeapp.impl.ActiveAppHandler"))
    }

    @Test fun onlyTheDedicatedNotificationChannelIsFiltered() {
        val channels = listOf("PLATO_NOTI", "MESSAGE_NOTI", "HINT_NOTI", "CLIPBOARD_NOTI", "PROGRESS_NOTI", null)
        assertEquals(channels.drop(1), channels.filterNot(Options()::blocksChannel))
        for (off in listOf(Feature.PUSH, Feature.NOTIFICATIONS)) {
            assertEquals(channels, channels.filterNot(Options(Feature.defaults - off)::blocksChannel))
        }
    }

    @Test fun privacyAndImageSettingsHaveNoEffectOnPrivacyConsentOrVoiceInput() {
        val keys = listOf("pref_key_ai_model_optimization", "pref_key_personalize_ad",
            "pref_key_ai_peitu_switch", "pref_key_privacy", "pref_key_voice")
        assertEquals(keys.drop(2), keys.filterNot(Options(setOf(Feature.PRIVACY))::blocksSetting))
        assertEquals(keys.drop(3), keys.filterNot(Options()::blocksSetting))
        assertEquals(keys, keys.filterNot(Options(emptySet())::blocksSetting))
    }

    @Test fun disabledDestinationsStayBlockedWhenAnOnlineShortcutIsRenamed() {
        val routes = listOf("openocrpage", "openvoiceminute", "opencsjgamecenter", "openCSJGame",
            "opencmgamesdk", "opencmgame", "housekeeping", "openchatlist", "platochatlist",
            "platochat", "openchat", "openofferwall", "openaifontdetail", "opencsjdramatheater")
        assertEquals(routes.take(2), routes.filterNot { Options().blocksShortcut("活动", "$it?from=home") })
        val optional = Options(setOf(Feature.OCR, Feature.MEETING))
        assertEquals(routes.drop(2), routes.filterNot { optional.blocksShortcut(null, it) })
        assertEquals(false, Options().blocksShortcut("我的", "openwallpaperlist?jump=openchat"))
    }

    @Test fun mixedShopRowsKeepRegularFontsAndNonAdItems() {
        val rows = listOf("BANNER", "H1_LIST2", "H1_LIST3", null)
        val data = listOf("advert", "normal", "advertiser", null)
        val withoutFont = Options(setOf(Feature.AI_FONT))
        val withoutAds = Options(setOf(Feature.ADS))
        assertEquals(rows - "H1_LIST2", rows.filterNot(withoutFont::blocksShopRow))
        assertEquals(data, data.filterNot(withoutFont::blocksShopItem))
        assertEquals(rows, rows.filterNot(withoutAds::blocksShopRow))
        assertEquals(data.drop(1), data.filterNot(withoutAds::blocksShopItem))
    }

    @Test fun personalPageOnlyCompactsTheKnownShortcutRow() {
        val tiles = listOf("皮肤", "字体", "灵感语录", "积分福利", "更多")
        assertEquals(listOf(0, 1, 2, 4), Options().visiblePersonalTiles(tiles))
        assertEquals(null, Options(Feature.defaults - Feature.REWARDS).visiblePersonalTiles(tiles))
        assertEquals(null, Options().visiblePersonalTiles(listOf("设置", "积分福利", "我的资料")))
        val promo = listOf("Banner", "ExternalAd", "DouYinGame", "DouYinDrama", "DouYinVideo", "NativeContent")
        assertEquals(listOf("NativeContent"), promo.filterNot(Options()::blocksFeedCard))
        assertEquals(promo.drop(2), promo.filterNot(Options(setOf(Feature.ADS))::blocksFeedCard))
        assertEquals(promo, promo.filterNot(Options(emptySet())::blocksFeedCard))
    }

    @Test fun recognizesDedicatedCursorGroupsAndCommercialDestinationsWithoutTitleSubstringMatching() {
        val standard = Options()
        assertEquals(true, standard.blocksFeedGroup("最新动态", null, true))
        assertEquals(true, standard.blocksFeedGroup("福利", "openofferwall?src=1", false))
        assertEquals(false, standard.blocksFeedGroup("作者上新", null, false))
        assertEquals(false, standard.blocksFeedGroup("游戏键盘", "openwallpaperlist", false))
        assertEquals(false, Options(Feature.defaults - Feature.CURSOR).blocksFeedGroup("光标宝宝", null, true))
    }

    @Test fun persistentKeysAreUniqueAndOptInFeaturesStayOff() {
        val all = Feature.entries
        assertEquals(all.size, all.map { it.key }.distinct().size)
        assertEquals("hide_writer", Feature.WRITER.key)
        assertEquals("hide_ciyu", Feature.COMMUNITY.key)
        assertEquals(setOf(Feature.OCR, Feature.MEETING, Feature.BLOCK_UPDATES, Feature.HIDE_LAUNCHER),
            all.toSet() - Feature.defaults)
        val children = setOf(Feature.PUSH, Feature.ALARMS, Feature.REWARDS_NOTICE)
        assertEquals(children, all.filter { it.parent == Feature.NOTIFICATIONS }.toSet())
        for (child in children) {
            val selected = Options(Feature.defaults - child)
            assertEquals(children - child, children.filterTo(mutableSetOf(), selected::removes))
        }
    }

    @Test fun blockingApplicationUpdatesLeavesResourceUpdatesAndTheLauncherAlone() {
        val defaults = Options()
        val blocked = Options(Feature.defaults + Feature.BLOCK_UPDATES)
        assertEquals(false, defaults.blocksSetting("update"))
        assertEquals(true, blocked.blocksSetting("update"))
        assertEquals(false, blocked.blocksSetting("pref_key_update_baibian_resources_in_wifi"))
        assertEquals(true, blocked.blocksUpdate("soft", "com.baidu.input.noti.notiv3.SoftHandler"))
        assertEquals(false, defaults.blocksUpdate("soft", "com.baidu.input.noti.notiv3.SoftHandler"))
        assertEquals(false, blocked.blocksUpdate("soft", "com.baidu.input.noti.notiv3.CellWordHandler"))
        assertEquals(true, blocked.blocksInstaller(7))
        assertEquals(false, defaults.blocksInstaller(7))
        for (resource in listOf(5, 6, 8, 27, 30)) assertEquals(false, blocked.blocksInstaller(resource))
        assertEquals(false, blocked.blocksUpdate("privacy_update", "com.baidu.input.noti.notiv3.PrivacyUpdateHandler"))
        assertEquals(false, blocked.blocksUpdate("pushword", "com.baidu.input.noti.notiv3.CellUpdateHandler"))
    }

    @Test fun desktopShortcutIsSeparateFromInputAndUpdateOptions() {
        val original = Options()
        val hide = Options(Feature.defaults + Feature.HIDE_LAUNCHER)
        assertEquals(false, original.removes(Feature.HIDE_LAUNCHER))
        assertEquals(false, hide.removes(Feature.BLOCK_UPDATES))
        assertEquals(true, hide.removes(Feature.HIDE_LAUNCHER))
        assertEquals(false, hide.blocksMenu("CLICK_INDEX_SETTING"))
        assertEquals(false, hide.blocksSetting("update"))
    }

    @Test fun overridesAcceptOnlyPositiveWholeNumbersAndClearToHostDefaults() {
        val empty = Options()
        for (key in Limit.entries) {
            assertEquals(null, empty.limit(key))
            assertEquals(null, key.parse("   "))
            assertEquals(42, key.parse(" 42 "))
            for (invalid in listOf("0", "-3", "1.2", "2k", "2147483648")) {
                assertEquals(true, runCatching { key.parse(invalid) }.isFailure)
            }
        }
        val customized = Options(limits = mapOf(Limit.CLIP_COUNT to 720, Limit.PHRASE_COUNT to 610,
            Limit.CLIP_LENGTH to 9000, Limit.PHRASE_LENGTH to 5000))
        assertEquals(720, customized.limit(Limit.CLIP_COUNT))
        assertEquals(610, customized.limit(Limit.PHRASE_COUNT))
        assertEquals(9000, customized.limit(Limit.CLIP_LENGTH))
        assertEquals(5000, customized.limit(Limit.PHRASE_LENGTH))
        assertEquals(32767, Limit.PHRASE_LENGTH.parse("32767"))
        assertEquals(true, runCatching { Limit.PHRASE_LENGTH.parse("32768") }.isFailure)
    }

    @Test fun clipLimitAffectsOnlyLocalHistoryAndKeepsSurrogatePairsWhole() {
        val short = Options(emptySet(), mapOf(Limit.CLIP_LENGTH to 3))
        assertEquals("甲乙", short.historyText("甲乙😃丙"))
        assertEquals("甲😃", short.historyText("甲😃丙"))
        assertEquals("甲乙丙", short.historyText("甲乙丙丁"))
        assertEquals("甲😃丙", Options().historyText("甲😃丙"))
        assertEquals("😃丙", short.historyText("😃丙"))
        assertEquals("", Options(limits = mapOf(Limit.CLIP_LENGTH to 1)).historyText("😃"))
        assertEquals(false, short.exceeds(Limit.PHRASE_LENGTH, 10000))
        assertEquals(true, short.exceeds(Limit.CLIP_LENGTH, 4))
        assertEquals(false, short.exceeds(Limit.CLIP_LENGTH, 3))
    }

    @Test fun phraseCountUsesTheChosenGroupAndIconChangesAreImmediate() {
        val options = Options(emptySet(), mapOf(Limit.PHRASE_COUNT to 500))
        assertEquals(null, Options().phraseFull(300))
        assertEquals(false, options.phraseFull(499))
        assertEquals(true, options.phraseFull(500))
        assertEquals(true, options.phraseFull(Long.MAX_VALUE))
        assertEquals(false, options.requiresRestart(options.copy(selected = setOf(Feature.HIDE_LAUNCHER))))
        assertEquals(true, options.requiresRestart(options.copy(selected = setOf(Feature.BLOCK_UPDATES))))
        assertEquals(true, options.requiresRestart(Options(emptySet())))
    }

    @Test fun clippingTheLocalListKeepsItsOrderAndDoesNotDeleteRecords() {
        val stored = arrayListOf("置顶", "最近", "上一条")
        val settings = Options(emptySet(), mapOf(Limit.CLIP_COUNT to 2))
        val visible = settings.visibleClips(stored)
        assertEquals(listOf("置顶", "最近"), visible)
        assertEquals(3, stored.size)
        assertEquals(true, Options().visibleClips(stored) === stored)
        assertEquals(true, settings.visibleClips(visible) === visible)
        assertEquals("甲乙丙", settings.historyText("甲乙丙"))
    }
}
