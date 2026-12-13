package dev.hgnk.bimeenhanced

/** Rules for the supported APK. All unknown host items retain their original behavior. */
internal data class Options(
    val selected: Set<Feature> = Feature.defaults,
    val limits: Map<Limit, Int> = emptyMap()
) {
    fun limit(key: Limit) = limits[key]

    fun phraseFull(count: Long): Boolean? = limit(Limit.PHRASE_COUNT)?.let { count >= it }

    fun requiresRestart(active: Options) = limits != active.limits ||
        selected - Feature.HIDE_LAUNCHER != active.selected - Feature.HIDE_LAUNCHER

    fun exceeds(key: Limit, length: Int) = length > (limit(key) ?: Int.MAX_VALUE)

    fun <T> visibleClips(items: List<T>): List<T> {
        val max = limit(Limit.CLIP_COUNT) ?: return items
        return if (items.size <= max) items else ArrayList(items.subList(0, max))
    }

    fun historyText(text: String): String {
        val max = limit(Limit.CLIP_LENGTH) ?: return text
        if (text.length <= max) return text
        val split = text[max - 1].isHighSurrogate() && text[max].isLowSurrogate()
        return text.take(if (split) max - 1 else max)
    }

    val hideWriter get() = removes(Feature.WRITER)
    val hideCiyu get() = removes(Feature.COMMUNITY)

    fun removes(feature: Feature) = feature in selected &&
        (feature.parent == null || feature.parent in selected)

    // Host IDs: home 0, fonts 5, personal 4, community 8, messages 9. Publish is a button.
    fun mainTabs(original: IntArray): IntArray =
        if (hideCiyu && original.contentEquals(intArrayOf(0, 5, 9, 4))) intArrayOf(0, 5, 4)
        else original

    fun destinationTab(id: Int): Int = if (hideCiyu && (id == 8 || id == 9)) 0 else id

    // Both Tietu (2) and the legacy Doutu (3) display 斗图 in the supported build.
    fun blocksEmotion(type: Int) = removes(Feature.DOUTU) && (type == 2 || type == 3)

    fun blocksChannel(channel: String?) = channel == "PLATO_NOTI" && removes(Feature.PUSH)

    // ImeUpdateActivity multiplexes software, dictionary, emoji and theme installers.
    fun blocksInstaller(type: Int) = type == 7 && removes(Feature.BLOCK_UPDATES)

    // H1List2ItemDataPresenter is the handwriting creation card in this version.
    fun blocksShopRow(type: String?) = type == "H1_LIST2" && removes(Feature.AI_FONT)

    fun blocksShopItem(type: String?) = type == "advert" && removes(Feature.ADS)

    fun blocksFeedGroup(title: String?, route: String?, cursorGroup: Boolean): Boolean =
        (cursorGroup && removes(Feature.CURSOR)) || blocksShortcut(title, route)

    fun blocksFeedCard(kind: String): Boolean = when (kind) {
        "Banner", "ExternalAd" -> removes(Feature.ADS)
        "DouYinGame" -> removes(Feature.GAMES)
        "DouYinDrama", "DouYinVideo" -> removes(Feature.DRAMA)
        else -> false
    }

    fun visiblePersonalTiles(labels: List<String?>): List<Int>? {
        if ("皮肤" !in labels || "字体" !in labels || "更多" !in labels) return null
        return labels.indices.filterNot { blocksShortcut(labels[it], null) }
            .takeIf { it.size in 2 until labels.size }
    }

    fun blocksObserver(contract: String): Boolean = when (contract) {
        "com.baidu.input.aicard.IAICard",
        "com.baidu.input.aicreation.api.IAICreationAggregation" -> hideWriter
        "com.baidu.input.circlepanel.bpi.CirclePanelModuleInterface",
        "com.baidu.input.goods.shop.lifecycle.IGoodsImeObserver" -> hideCiyu
        "com.baidu.input.imeaisearch.api.IAISearchModule" -> removes(Feature.AI_SEARCH)
        "com.baidu.input.platochat.api.cocomodule.IPlatoChatListener" -> removes(Feature.CHAT)
        "com.baidu.input.cocomodule.aifont.IAiFont" -> removes(Feature.AI_FONT)
        "com.baidu.input.cursormate.api.ICursorMateModule" -> removes(Feature.CURSOR)
        "com.baidu.input.ocrapi.IOcrApiProvider" -> removes(Feature.OCR)
        "com.baidu.input.push.api.IPush" -> removes(Feature.PUSH)
        "com.baidu.input.textchain.api.ITextChainService",
        "com.baidu.input.custom_channel_content.api.ICustomChannelContent",
        "com.baidu.input.appranker.api.IAppRanker" -> removes(Feature.ADS)
        "com.baidu.input.cocomodule.datacollection.IDataCollection",
        "com.baidu.input.packagenamecollector.api.IPackageNameCollector",
        "com.baidu.input.duration.api.IDurationStats",
        "com.baidu.input.ubc.lifecycle.IUBCImeLifecycle",
        "com.baidu.input.activeapp.api.IActiveAppLifecycle" -> removes(Feature.PRIVACY)
        else -> false
    }

    // The same update center serves dictionaries, voice models and regular emoji.
    // Match the server key AND the consumer, keeping shared image generation and payments.
    fun blocksUpdate(key: String?, handler: String?): Boolean {
        val extra = extraUpdates[key]
        if (extra != null) return removes(extra.first) && handler == extra.second
        if (!hideWriter || handler == null) return false
        val expected = when (key) {
            "cand_trans_conf" -> "candicon.SuperCreateCandIconTransNotiHandler"
            "ime_ai_detail_page_prompt_conf" -> "noticenter.WenXinConfigNotiHandler"
            "ime_ai_corpus" -> "noticenter.AIComposePresetDataHandler"
            "scene_group_type" -> "noticenter.SmartCloudCandSceneGroupNotiHandler"
            "character_emoji_tab_group" -> "noticenter.AIChatEmojiTextPresetDataHandler"
            "special_character_tab_group" -> "noticenter.AIChatSpecialCharPresetDataHandler"
            "communitycreation" -> "generative.promoteessay.scene.PromoteEssaySceneHandler"
            "love_master_important_scene_conf" -> "generative.lovemaster.scene.AILoveMasterKeySceneNotiHandler"
            "ime_blessings_calendar_conf" -> "generative.wishmaster.beans.AIWishMasterCalendarConfigNotiHandler"
            else -> return false
        }
        return handler == "com.baidu.input.aicard.impl.$expected"
    }

    private companion object {
        val extraUpdates = mapOf(
            "soft" to (Feature.BLOCK_UPDATES to "com.baidu.input.noti.notiv3.SoftHandler"),
            "ime_gc_panel_push" to (Feature.COMMUNITY to "com.baidu.input.goods.shop.network.noticenter.GoodsPanelMessageHandler"),
            "ads" to (Feature.ADS to "com.baidu.input.noti.notiv3.AdsHandler"),
            "activity_advertisement" to (Feature.ADS to "com.baidu.input.noti.notiv3.PanelShowBannerHandler"),
            "last_update_activity_time" to (Feature.ADS to "com.baidu.input.noti.notiv3.OperatingActivityHandler"),
            "panel_white_data" to (Feature.ADS to "com.baidu.input.noti.notiv3.RealtimeAdvertisementHandler"),
            "ai_help_activity" to (Feature.ADS to "com.baidu.input.noti.notiv3.CandOpResourceHandler"),
            "ask_good_reviews" to (Feature.ADS to "com.baidu.input.appranker.impl.AppRankerNotiHandler"),
            "adv_bidding_strategy_conf" to (Feature.ADS to "com.baidu.input.ad.impl.strategy.repo.AdBiddingStrategyConfigHandler"),
            "insert_ad_conf" to (Feature.ADS to "com.baidu.input.ad.impl.interstitial.repo.InterstitialAdNotiHandler"),
            "ime_text_link_adv" to (Feature.ADS to "com.baidu.input.textchain.impl.noti.TextChainNotiHandler"),
            "popup_content_confs" to (Feature.ADS to "com.baidu.input.custom_channel_content.impl.CustomChannelNotiHandler"),
            "svip_activity" to (Feature.ADS to "com.baidu.input.imemember.impl.activity.MemberActivityConfigHandler"),
            "serverlog" to (Feature.PRIVACY to "com.baidu.input.noti.notiv3.ServerLogHandler"),
            "mobile_log_salvage" to (Feature.PRIVACY to "com.baidu.input.feedback.impl.noti.DataCollectorHandler"),
            "active_apps" to (Feature.PRIVACY to "com.baidu.input.activeapp.impl.ActiveAppHandler"),
            "jfq_app_down_conf" to (Feature.REWARDS to "com.baidu.input.pointswall.impl.repo.PointWallAppDownConfIdNotiHandler"),
            "jfq_login_conf" to (Feature.REWARDS to "com.baidu.input.pointswall.impl.repo.PointWallLoginConfNotiHandler"),
            "robot_emotion_resource" to (Feature.CHAT to "com.baidu.input.platochat.impl.v2.noti.AIFriendsEmotionResNotiHandler"),
            "sticker_panel_reco" to (Feature.DOUTU to "com.baidu.input.emotion.data.manager.reco.StickerPanelRecoHandler")
        )
    }

    // Use host enum names instead of unstable ordinals.
    fun blocksMenu(name: String?): Boolean = when (name) {
        "CLICK_INDEX_SUPER_CREATE" -> hideWriter
        "CLICK_INDEX_CIYU", "CLICK_INDEX_CIYU_NEW", "CLICK_INDEX_CIRCLE" -> hideCiyu
        "CLICK_INDEX_SEARCH" -> removes(Feature.AI_SEARCH)
        "CLICK_INDEX_AI_PEITU", "CLICK_INDEX_AI_PEITU_OPEN" -> removes(Feature.ILLUSTRATION)
        "CLICK_INDEX_MINI_GAME" -> removes(Feature.GAMES)
        "CLICK_INDEX_HOUSE_KEEPING" -> removes(Feature.HOUSEKEEPING)
        "CLICK_INDEX_OCR" -> removes(Feature.OCR)
        "CLICK_INDEX_MEETING" -> removes(Feature.MEETING)
        else -> false
    }

    fun blocksSetting(key: String?): Boolean = when (key) {
        "update" -> removes(Feature.BLOCK_UPDATES)
        "pref_key_ai_chat_setting", "pref_key_smart_cloud_word",
        "pref_key_smart_cloud_word_prediction", "pref_key_smart_cloud_word_re_error",
        "pref_key_smart_cloud_recommend" -> hideWriter
        "CIYU_SWITCH" -> hideCiyu
        "pref_key_ai_model_optimization", "pref_key_personalize_ad" -> removes(Feature.PRIVACY)
        "pref_key_ai_peitu_switch" -> removes(Feature.ILLUSTRATION)
        else -> false
    }

    fun blocksShortcut(label: String?, destination: String?): Boolean {
        if (hideCiyu && label?.startsWith("次遇") == true) return true
        val feature = when (label) {
            "AI搜索", "AI 搜索", "AI搜尋" -> Feature.AI_SEARCH
            "神句配图", "神句造图", "神句配圖" -> Feature.ILLUSTRATION
            "AI侃侃", "AI 侃侃" -> Feature.CHAT
            "AI造字", "AI 造字" -> Feature.AI_FONT
            "小游戏", "小遊戲" -> Feature.GAMES
            "家政服务", "家政服務" -> Feature.HOUSEKEEPING
            "看漫剧", "看漫劇", "看短剧", "短剧" -> Feature.DRAMA
            "光标宝宝", "光標寶寶" -> Feature.CURSOR
            "积分福利", "积分商城", "积分中心", "赚积分", "领奖励" -> Feature.REWARDS
            "文字扫描", "文字掃描" -> Feature.OCR
            "语音速记", "語音速記" -> Feature.MEETING
            "斗图", "鬥圖" -> Feature.DOUTU
            else -> null
        }
        if (feature != null && removes(feature)) return true
        when (label) {
            "圈子", "我的圈子" -> if (hideCiyu) return true
            "超会写", "超會寫" -> if (hideWriter) return true
        }
        return when (destination?.substringBefore('?')?.lowercase()) {
            "openaggregationhome", "openaggregationchat", "openaiwrite" -> hideWriter
            "opengoodsshop", "opencirclesquare" -> hideCiyu
            "openaisearch" -> removes(Feature.AI_SEARCH)
            "openocrpage" -> removes(Feature.OCR)
            "openvoiceminute" -> removes(Feature.MEETING)
            "opencsjgamecenter", "opencsjgame", "opencmgamesdk", "opencmgame" -> removes(Feature.GAMES)
            "housekeeping" -> removes(Feature.HOUSEKEEPING)
            "openchatlist", "platochatlist", "platochat", "openchat" -> removes(Feature.CHAT)
            "opencursormate", "openmycursormate" -> removes(Feature.CURSOR)
            "opencsjdramadetail", "opencsjdramatheater" -> removes(Feature.DRAMA)
            "openofferwall" -> removes(Feature.REWARDS)
            "openaifontdetail" -> removes(Feature.AI_FONT)
            else -> false
        }
    }
}
