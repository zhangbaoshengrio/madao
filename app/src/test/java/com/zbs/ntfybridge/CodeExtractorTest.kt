package com.zbs.ntfybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeExtractorTest {
    @Test fun cnBracket() = assertEquals("123456", CodeExtractor.extract("【某平台】验证码 123456，5分钟内有效"))
    @Test fun cnColon() = assertEquals("4821", CodeExtractor.extract("您的验证码是：4821，请勿泄露"))
    @Test fun codeFirst() = assertEquals("987654", CodeExtractor.extract("987654 为您的登录验证码"))
    @Test fun english() = assertEquals("246810", CodeExtractor.extract("Your verification code is 246810."))
    @Test fun noKeyword() = assertNull(CodeExtractor.extract("快递已到，取件码在柜子 123456"))
    @Test fun noDigits() = assertNull(CodeExtractor.extract("验证码已发送"))
    @Test fun longNumberIgnored() = assertNull(CodeExtractor.extract("验证码 1234567890123"))

    // —— 动态密码类短信（银行）——
    @Test fun bankDynamicPassword() = assertEquals(
        "073098",
        CodeExtractor.extract("95508：【广发银行】切勿泄露动态密码！您尾号6294广发银行信用卡正在网上支付验证，交易金额：10.00；币种：印度卢比。动态密码：073098"),
    )
    @Test fun dynamicPasswordSimple() = assertEquals("582013", CodeExtractor.extract("您的动态密码为582013，5分钟内有效"))
    @Test fun oneTimePassword() = assertEquals("4471", CodeExtractor.extract("一次性密码：4471，请勿转告他人"))

    // —— 误判防护 ——
    @Test fun yearIsNotACode() = assertNull(CodeExtractor.extract("Please verify your subscription for 2027 newsletter"))
    @Test fun ambiguousFallbackIsRejected() = assertNull(CodeExtractor.extract("verify order 12345 shipped to box 67890"))

    // 监听器实际拼出来的文本：标题(主题名) + 正文 + bigText
    @Test fun realNotificationTextFromCcb() {
        val body = "95533：【建设银行】动态密码是589372，您尾号6989的龙卡信用卡境外网上支付10.00。任何索要动态密码的都是骗子，千万别给别人"
        assertEquals("589372", CodeExtractor.extract("zhangbaosheng_rio\n$body\n$body"))
    }
}
