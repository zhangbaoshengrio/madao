package com.zbs.ntfybridge

/** 纯函数：从通知文本中提取验证码。没有关键字或没有可靠的验证码则返回 null。 */
object CodeExtractor {
    private const val KW =
        "验证码|校验码|动态码|确认码|安全码|动态密码|一次性密码|短信密码|验证密码|校验密码|" +
            "verification code|verify code|otp|passcode|code"
    private val keyword = Regex(
        "验证码|校验码|动态码|确认码|安全码|动态密码|一次性密码|短信密码|验证密码|校验密码|verification|verify|otp|passcode|code",
        RegexOption.IGNORE_CASE,
    )

    // 关键字后面紧跟（只隔冒号、“是/为/is”、空格）的 4–8 位数字：最可靠，优先使用。
    // 例：“动态密码：073098”“验证码是 123456”“code is 246810”
    private val tight = Regex(
        "(?:$KW)(?:\\s|[:：]|是|为|is|are)*([0-9]{4,8})(?![0-9A-Za-z])",
        RegexOption.IGNORE_CASE,
    )
    // 数字在前、关键字在后：“987654 为您的登录验证码”
    private val afterDigits = Regex(
        "(?<![0-9A-Za-z])([0-9]{4,8})(?![0-9A-Za-z])[^0-9]{0,12}(?:为|是)?[^0-9]{0,6}(?:$KW)",
        RegexOption.IGNORE_CASE,
    )
    // 关键字后 20 个字符内出现数字：较宽松，排在最后的“有依据”规则
    private val nearKeyword = Regex(
        "(?:$KW)[^0-9A-Za-z]{0,20}([0-9]{4,8})(?![0-9])",
        RegexOption.IGNORE_CASE,
    )
    private val anyDigits = Regex("(?<![0-9A-Za-z])([0-9]{4,8})(?![0-9A-Za-z])")
    private val yearLike = Regex("(?:19|20)[0-9]{2}")

    fun extract(text: String): String? {
        if (text.isBlank() || !keyword.containsMatchIn(text)) return null
        tight.find(text)?.let { return it.groupValues[1] }
        afterDigits.find(text)?.let { return it.groupValues[1] }
        nearKeyword.find(text)?.let { return it.groupValues[1] }
        // 兜底：全文只有一个像验证码的数字才用；年份（如 2027）不算；有多个候选就宁可不复制
        val candidates = anyDigits.findAll(text).map { it.groupValues[1] }
            .filterNot { it.length == 4 && yearLike.matches(it) }.toList()
        return candidates.singleOrNull()
    }
}
