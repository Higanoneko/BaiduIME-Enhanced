package dev.hgnk.bimeenhanced

/** The two original preference keys survive upgrades from 1.0. */
internal enum class Feature(
    val key: String,
    val label: String,
    val defaultOn: Boolean = true,
    val parent: Feature? = null,
    val section: String? = null
) {
    WRITER("hide_writer", "超会写", section = "输入与智能工具"),
    AI_SEARCH("ai_search", "AI 搜索"),
    ILLUSTRATION("illustration", "神句配图"),
    CHAT("plato", "AI 侃侃"),
    AI_FONT("ai_font", "AI 造字"),
    OCR("ocr", "文字扫描", false),
    MEETING("meeting", "语音速记", false),
    DOUTU("doutu", "表情里的斗图"),
    COMMUNITY("hide_ciyu", "次遇社区、发布和消息", section = "社区与商业功能"),
    GAMES("mini_games", "小游戏"),
    HOUSEKEEPING("housekeeping", "家政服务"),
    DRAMA("drama", "看漫剧与短剧推荐"),
    CURSOR("cursor", "光标宝宝"),
    REWARDS("rewards", "积分福利与激励视频"),
    ADS("ads", "广告与推广弹窗", section = "广告与隐私"),
    PRIVACY("privacy", "统计、标识与后台上报"),
    NOTIFICATIONS("notifications", "广告、召回及以下通知", section = "通知过滤"),
    PUSH("push", "应用推送", parent = NOTIFICATIONS),
    ALARMS("alarms", "AI 侃侃叫早及媒体提醒", parent = NOTIFICATIONS),
    REWARDS_NOTICE("reward_notice", "签到与每日任务提醒", parent = NOTIFICATIONS),
    BLOCK_UPDATES("block_updates", "禁止检查更新和自动更新", false, section = "应用管理"),
    HIDE_LAUNCHER("hide_launcher", "隐藏百度输入法桌面图标", false);

    companion object {
        val defaults: Set<Feature> = entries.filterTo(mutableSetOf()) { it.defaultOn }
    }
}
