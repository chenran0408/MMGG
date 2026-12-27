package com.leaf.hyperdragshare.codex

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Adapted for MMGG on 2026-12-27 from https://github.com/SednaMi/HyperHalo
 * (SmartEntityExtractor.kt and QuickConversionEngine.kt, GPL-3.0).
 */
enum class SmartTextHintKind { PickupCode, VerificationCode, ShareCode, Conversion }
data class SmartTextHint(val kind: SmartTextHintKind, val badge: String, val displayValue: String, val copyValue: String)

private val pickupContextRegex = Regex(
    "(?i)取件码|提货码|取货码|凭码|丰巢|菜鸟|驿站|快递柜|速递易|妈妈驿站|兔喜|近邻宝|格口|货架"
)
private val pickupCandidateRegex = Regex(
    "(?i)(?<![\\w-])(?:[A-Z]-?\\d{1,3}-\\d{2,4}|\\d{1,3}-\\d{1,3}-\\d{2,4}|\\d{4,8})(?![\\w-])"
)
private val datePrefixRegex = Regex("^\\d{4}(?:[-/.]\\d{1,2}[-/.]\\d{1,2}|年\\d{1,2}月)")
private val hotlinePrefixRegex = Regex("^(?:400|800)-\\d{3}-\\d{4}$")
private val otpContextRegex = Regex(
    "(?i)验证码|校验码|动态码|确认码|安全码|登录码|注册码|verification\\s+code|security\\s+code|passcode|\\botp\\b"
)
private val otpCandidateRegex = Regex("(?<![\\d-])\\d{4,8}(?![\\d-])")
private val currencyOrTailPrefixRegex = Regex("(?:[¥$€£￥]|尾号)\\s*$")
private val otpBadSuffixRegex = Regex("^\\s*(?:年|月|日|分钟|小时|秒|元|块)")
private val dateStartRegex = Regex("^\\d{4}(?:[-/.]\\d|年)")
private val urlOrHexRegex = Regex("(?i)https?://|\\b0x[0-9a-f]+\\b")
private const val ZONE_PATTERN =
    "UTC[+-]\\d{1,2}(?::\\d{2})?|GMT[+-]\\d{1,2}(?::\\d{2})?|UTC|GMT|PST|PDT|EST|EDT|MST|MDT|BST|CET|CEST|JST|KST|IST|SGT|HKT|AEST|AEDT"
private val timeWithZoneRegex = Regex(
    "(?i)^(?:($ZONE_PATTERN)\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(AM|PM)?(?:\\s+($ZONE_PATTERN))?$"
)
private val zoneOffsetMinutes = mapOf(
    "UTC" to 0, "GMT" to 0,
    "PST" to -8 * 60, "PDT" to -7 * 60,
    "MST" to -7 * 60, "MDT" to -6 * 60,
    "EST" to -5 * 60, "EDT" to -4 * 60,
    "BST" to 60, "CET" to 60, "CEST" to 2 * 60,
    "IST" to 5 * 60 + 30,
    "SGT" to 8 * 60, "HKT" to 8 * 60,
    "JST" to 9 * 60, "KST" to 9 * 60,
    "AEST" to 10 * 60, "AEDT" to 11 * 60,
)
private val heightRegex = Regex("""^(\d{1,2})'\s*(\d{1,2})"$""")
private val storageRegex = Regex("""^(\d+(?:\.\d+)?)\s*(TB|GB|MB|KB)$""")
private val caseSensitiveSingleUnitRegex = Regex("""^(\d+(?:\.\d+)?)\s*(g|m|L)$""")
private val unitRegex = Regex(
    """(?i)^(-?\d+(?:\.\d+)?)\s*(°F|℉|°C|℃|mi|英里|km|ft|英尺|in|英寸|yd|cm|mm|lb|lbs|磅|kg|oz|盎司|gal|加仑|mL|fl\s?oz|mph|km/h|sq\s?ft|平方英尺|ft²|m²|平方米)$"""
)
private val timeOutputFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.ROOT)

fun extractSmartTextHint(
    rawText: String,
    nowMillis: Long = System.currentTimeMillis(),
    localZoneId: ZoneId = ZoneId.systemDefault(),
): SmartTextHint? {
    val text = rawText.trim()
    if (text.isEmpty()) return null
    val textOutsideUrls = DeobfuscatedUrlExtractor.stripHttpUrls(text)
    if (pickupContextRegex.containsMatchIn(textOutsideUrls)) {
        val code = pickupCandidateRegex.findAll(textOutsideUrls).firstOrNull { match ->
            val value = match.value
            val before = textOutsideUrls.substring(0, match.range.first).takeLast(6)
            val fromMatch = textOutsideUrls.substring(match.range.first)
            !datePrefixRegex.containsMatchIn(fromMatch) &&
                !hotlinePrefixRegex.matches(value) &&
                !currencyOrTailPrefixRegex.containsMatchIn(before)
        }?.value
        if (code != null) return SmartTextHint(SmartTextHintKind.PickupCode, "取件码", code, code)
    }
    if (otpContextRegex.containsMatchIn(textOutsideUrls)) {
        val code = otpCandidateRegex.findAll(textOutsideUrls).firstOrNull { m ->
            val before = textOutsideUrls.substring(0, m.range.first).takeLast(6)
            val after = textOutsideUrls.substring(m.range.last + 1).take(8)
            !currencyOrTailPrefixRegex.containsMatchIn(before) &&
                !otpBadSuffixRegex.containsMatchIn(after) &&
                !dateStartRegex.containsMatchIn(textOutsideUrls.substring(m.range.first))
        }
        if (code != null) return SmartTextHint(SmartTextHintKind.VerificationCode, "验证码", code.value, code.value)
    }
    DeobfuscatedUrlExtractor.extractShareCode(textOutsideUrls)?.let {
        return SmartTextHint(SmartTextHintKind.ShareCode, "提取码", it, it)
    }
    val nonWsCount = text.count { !it.isWhitespace() }
    if (nonWsCount !in 2..30 || text.count { it == '\n' } > 2 || urlOrHexRegex.containsMatchIn(text)) return null
    tryConvertTimezone(text, nowMillis, localZoneId)?.let { return it }
    heightRegex.matchEntire(text)?.let { height ->
        val feet = height.groupValues[1].toInt()
        val inches = height.groupValues[2].toInt()
        if (feet in 1..9 && inches in 0..11) {
            val cm = String.format(Locale.ROOT, "%.1f cm", (feet * 12 + inches) * 2.54)
            return SmartTextHint(SmartTextHintKind.Conversion, "换算", cm, cm)
        }
    }
    storageRegex.matchEntire(text)?.let { storage ->
        val amount = storage.groupValues[1].toDoubleOrNull() ?: return null
        if (amount <= 0.0) return null
        val converted = when (storage.groupValues[2]) {
            "TB" -> formatMeasure(amount * 1_000_000_000_000.0 / 1_073_741_824.0, "GiB")
            "GB" -> formatMeasure(amount * 1_000_000_000.0 / 1_073_741_824.0, "GiB")
            "MB" -> formatMeasure(amount * 1_000_000.0 / 1_048_576.0, "MiB")
            "KB" -> formatMeasure(amount * 1_000.0 / 1_024.0, "KiB")
            else -> return null
        }
        return SmartTextHint(SmartTextHintKind.Conversion, "换算", converted, converted)
    }
    caseSensitiveSingleUnitRegex.matchEntire(text)?.let { single ->
        val value = single.groupValues[1].toDoubleOrNull() ?: return null
        val converted = when (single.groupValues[2]) {
            "g" -> value / 1000.0 to "kg"
            "m" -> value / 0.3048 to "ft"
            "L" -> value * 0.2641720524 to "gal"
            else -> return null
        }
        val shown = formatMeasure(converted.first, converted.second)
        return SmartTextHint(SmartTextHintKind.Conversion, "换算", shown, shown)
    }
    val units = unitRegex.matchEntire(text) ?: return null
    val value = units.groupValues[1].toDoubleOrNull() ?: return null
    val unit = units.groupValues[2].lowercase(Locale.ROOT).replace(" ", "")
    val isTemperature = unit in setOf("°f", "℉", "°c", "℃")
    if (!isTemperature && value < 0.0) return null
    val converted = when (unit) {
        "°f", "℉" -> (value - 32.0) * 5.0 / 9.0 to "°C"
        "°c", "℃" -> value * 9.0 / 5.0 + 32.0 to "°F"
        "mi", "英里" -> value * 1.609344 to "km"
        "km" -> value / 1.609344 to "mi"
        "ft", "英尺" -> value * 0.3048 to "m"
        "in", "英寸" -> value * 2.54 to "cm"
        "yd" -> value * 0.9144 to "m"
        "cm" -> value / 100.0 to "m"
        "mm" -> value / 10.0 to "cm"
        "lb", "lbs", "磅" -> value * 0.45359237 to "kg"
        "kg" -> value / 0.45359237 to "lb"
        "oz", "盎司" -> value * 28.349523125 to "g"
        "gal", "加仑" -> value * 3.785411784 to "L"
        "ml" -> value / 1000.0 to "L"
        "floz" -> value * 29.5735295625 to "mL"
        "mph" -> value * 1.609344 to "km/h"
        "km/h" -> value / 1.609344 to "mph"
        "sqft", "平方英尺", "ft²" -> value * 0.09290304 to "m²"
        "m²", "平方米" -> value / 0.09290304 to "sq ft"
        else -> return null
    }
    val shown = formatMeasure(converted.first, converted.second)
    return SmartTextHint(SmartTextHintKind.Conversion, "换算", shown, shown)
}

private fun tryConvertTimezone(text: String, nowMillis: Long, localZoneId: ZoneId): SmartTextHint? {
    val timeMatch = timeWithZoneRegex.matchEntire(text) ?: return null
    val prefixZone = timeMatch.groupValues[1]
    val suffixZone = timeMatch.groupValues[5]
    if ((prefixZone.isEmpty() && suffixZone.isEmpty()) || (prefixZone.isNotEmpty() && suffixZone.isNotEmpty())) {
        return null
    }
    val zone = suffixZone.ifEmpty { prefixZone }.uppercase(Locale.ROOT)
    val hour = timeMatch.groupValues[2].toIntOrNull() ?: return null
    val minute = timeMatch.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null
    val meridiem = timeMatch.groupValues[4].uppercase(Locale.ROOT)
    if (minute !in 0..59 || (meridiem.isNotEmpty() && hour !in 1..12) || (meridiem.isEmpty() && hour !in 0..23)) {
        return null
    }
    val normalizedHour = when (meridiem) {
        "AM" -> hour % 12
        "PM" -> hour % 12 + 12
        else -> hour
    }
    val source = parseZoneOffset(zone) ?: return null
    val instant = Instant.ofEpochMilli(nowMillis)
    if (source.totalSeconds == localZoneId.rules.getOffset(instant).totalSeconds) return null
    val convertedTime = instant.atOffset(source)
        .withHour(normalizedHour)
        .withMinute(minute)
        .withSecond(0)
        .withNano(0)
        .atZoneSameInstant(localZoneId)
    val displayed = convertedTime.format(timeOutputFormatter)
    return SmartTextHint(SmartTextHintKind.Conversion, "换算", displayed, displayed)
}

private fun parseZoneOffset(zone: String): ZoneOffset? {
    zoneOffsetMinutes[zone]?.let { minutes ->
        return runCatching { ZoneOffset.ofTotalSeconds(minutes * 60) }.getOrNull()
    }
    val raw = when {
        zone.startsWith("UTC+") || zone.startsWith("UTC-") -> zone.drop(3)
        zone.startsWith("GMT+") || zone.startsWith("GMT-") -> zone.drop(3)
        else -> return null
    }
    val sign = if (raw.startsWith("-")) -1 else 1
    val parts = raw.drop(1).split(':')
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val mins = parts.getOrNull(1)?.toIntOrNull() ?: 0
    if (hours > 14 || mins !in 0..59 || (hours == 14 && mins > 0)) return null
    return runCatching { ZoneOffset.ofTotalSeconds(sign * (hours * 60 + mins) * 60) }.getOrNull()
}

private fun formatMeasure(value: Double, unit: String): String {
    val raw = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    val clean = if (raw == "-0") "0" else raw
    return "$clean $unit"
}
