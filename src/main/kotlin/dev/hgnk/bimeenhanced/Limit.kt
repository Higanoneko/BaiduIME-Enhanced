package dev.hgnk.bimeenhanced

internal enum class Limit(
    val key: String, val label: String, val hint: String, val maximum: Int = Int.MAX_VALUE
) {
    CLIP_LENGTH("clip_length", "剪贴板每条字数", "默认 7000"),
    CLIP_COUNT("clip_count", "剪贴板条数", "跟随原设置"),
    PHRASE_LENGTH("phrase_length", "常用语每条字数", "默认 3000", Short.MAX_VALUE.toInt()),
    PHRASE_COUNT("phrase_count", "常用语每组条数", "默认 300");

    fun parse(value: String): Int? {
        val digits = value.trim()
        if (digits.isEmpty()) return null
        require(digits.all { it in '0'..'9' })
        val number = digits.toInt()
        require(number in 1..maximum)
        return number
    }
}
