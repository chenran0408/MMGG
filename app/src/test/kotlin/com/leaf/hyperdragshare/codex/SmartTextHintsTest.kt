package com.leaf.hyperdragshare.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class SmartTextHintsTest {
    @Test fun extractsPickupOtpAndShareCodesInPriorityOrder() {
        assertEquals("3-2-108", extractSmartTextHint("丰巢取件码 3-2-108")?.copyValue)
        assertEquals("482913", extractSmartTextHint("验证码 482913")?.copyValue)
        assertEquals("482913", extractSmartTextHint("您尾号1234的卡正在登录，验证码482913")?.copyValue)
        assertEquals("3-2-108", extractSmartTextHint("联系电话 138-1234-5678，取件码 3-2-108")?.copyValue)
        assertEquals("abcd", extractSmartTextHint("提取码：abcd")?.copyValue)
        assertEquals("abcd", extractSmartTextHint("https://pan.baidu.com/s/1abc 提取码：abcd")?.copyValue)
        assertNull(extractSmartTextHint("https://example.com/callback?code=abcd1234"))
        assertNull(extractSmartTextHint("https://example.com/otp/123456"))
        assertNull(extractSmartTextHint("验证码 2026-12-27"))
        assertNull(extractSmartTextHint("丰巢取件码 2026-12-27"))
        assertNull(extractSmartTextHint("丰巢2026-12-27"))
        assertNull(extractSmartTextHint("丰巢 2026年12月27日"))
        assertNull(extractSmartTextHint("驿站热线 400-800-8888"))
    }

    @Test fun convertsTemperatureAndAvoidsOrdinaryNumbers() {
        assertEquals("37.78 °C", extractSmartTextHint("100°F")?.displayValue)
        assertEquals("-40 °C", extractSmartTextHint("-40°F")?.displayValue)
        assertEquals("180.3 cm", extractSmartTextHint("5'11\"")?.displayValue)
        assertNull(extractSmartTextHint("5G"))
        assertNull(extractSmartTextHint("100M"))
        assertNull(extractSmartTextHint("-5 kg"))
        assertNull(extractSmartTextHint("v2.4.8"))
        assertNull(extractSmartTextHint("https://example.com"))
        assertNull(extractSmartTextHint("123"))
    }

    @Test fun usesProvidedClockAndZoneForInputValidation() {
        assertNull(extractSmartTextHint("14:30 UTC", 1_700_000_000_000L, ZoneId.of("UTC")))
        assertNull(extractSmartTextHint("12:30:10 UTC", 1_700_000_000_000L, ZoneId.of("Asia/Shanghai")))
        assertNull(extractSmartTextHint("2026-01-01 14:30 UTC", 1_700_000_000_000L, ZoneId.of("Asia/Shanghai")))
        assertNull(extractSmartTextHint("room 10 PST", 1_700_000_000_000L, ZoneId.of("Asia/Shanghai")))
        assertEquals("2023-11-14 22:30 CST", extractSmartTextHint("14:30 UTC", 1_700_000_000_000L, ZoneId.of("Asia/Shanghai"))?.displayValue)
        assertEquals("2023-11-15 09:00 UTC", extractSmartTextHint("UTC+9 18:00", 1_700_000_000_000L, ZoneId.of("UTC"))?.displayValue)
        assertEquals("2023-11-15 14:30 CST", extractSmartTextHint("12:00 IST", 1_700_000_000_000L, ZoneId.of("Asia/Shanghai"))?.displayValue)
    }

    @Test fun convertsStorageUsingDecimalToBinaryUnits() {
        assertEquals("0.93 GiB", extractSmartTextHint("1GB")?.displayValue)
        assertEquals("476.84 GiB", extractSmartTextHint("512 GB")?.displayValue)
        assertEquals("931.32 GiB", extractSmartTextHint("1 TB")?.displayValue)
    }
}
