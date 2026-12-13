package ai.opencode.feature.session.pills

import ai.opencode.core.ui.appFormattingLocale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

fun formatTokens(total: Long, locale: Locale = appFormattingLocale()): String {
    val number = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 1
        minimumFractionDigits = 0
    }
    return when {
        total < 1_000 -> total.toString()
        total < 999_950 -> number.format(total / 1_000.0) + " к"
        total < 999_950_000 -> number.format(total / 1_000_000.0) + " млн"
        else -> number.format(total / 1_000_000_000.0) + " млрд"
    }
}

private val currencySymbols = mapOf("CNY" to "¥", "USD" to "$", "RUB" to "₽")

fun formatMoney(amount: Double, currency: String, locale: Locale = appFormattingLocale()): String {
    val number = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val prefix = currencySymbols[currency] ?: "$currency "
    return prefix + number.format(amount)
}

enum class TariffPeriod { Peak, Cheap }

data class Tariff(
    val period: TariffPeriod,
    val secondsUntilChange: Long,
    val nextChangeAt: Instant,
)

private val peakMinutes = listOf(60 until 240, 360 until 600)

private val chineseHolidays2026: Set<LocalDate> = buildSet {
    fun range(from: String, to: String) {
        var day = LocalDate.parse(from)
        val end = LocalDate.parse(to)
        while (!day.isAfter(end)) {
            add(day)
            day = day.plusDays(1)
        }
    }
    range("2026-01-01", "2026-01-03")
    range("2026-02-15", "2026-02-23")
    range("2026-04-04", "2026-04-06")
    range("2026-05-01", "2026-05-05")
    range("2026-06-19", "2026-06-21")
    range("2026-09-25", "2026-09-27")
    range("2026-10-01", "2026-10-07")
}

private fun isPeak(time: ZonedDateTime): Boolean {
    if (time.dayOfWeek == DayOfWeek.SATURDAY || time.dayOfWeek == DayOfWeek.SUNDAY) return false
    if (time.toLocalDate() in chineseHolidays2026) return false
    val minute = time.hour * 60 + time.minute
    return peakMinutes.any { minute in it }
}

fun tariffAt(now: Instant): Tariff {
    val time = now.atZone(ZoneOffset.UTC)
    val period = if (isPeak(time)) TariffPeriod.Peak else TariffPeriod.Cheap
    var probe = time.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
    val limit = time.plusDays(21)
    while (probe.isBefore(limit)) {
        val probePeriod = if (isPeak(probe)) TariffPeriod.Peak else TariffPeriod.Cheap
        if (probePeriod != period) {
            val at = probe.toInstant()
            return Tariff(period, Duration.between(now, at).seconds.coerceAtLeast(0), at)
        }
        probe = probe.plusMinutes(1)
    }
    return Tariff(period, 0, now)
}

fun tariffLabel(tariff: Tariff, locale: Locale = appFormattingLocale()): String {
    val prefix = if (tariff.period == TariffPeriod.Peak) "дор." else "деш."
    val seconds = tariff.secondsUntilChange.coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val rest = seconds % 60
    val time = if (hours > 0) {
        String.format(locale, "%d:%02d", hours, minutes)
    } else {
        String.format(locale, "%d:%02d", minutes, rest)
    }
    return "$prefix $time"
}

data class Balance(val currency: String, val total: Double, val available: Boolean)

fun parseBalance(json: String): Balance? = runCatching {
    val root = Json.parseToJsonElement(json).jsonObject
    val available = root["is_available"]?.jsonPrimitive?.booleanOrNull ?: false
    val infos = root["balance_infos"]?.jsonArray ?: return null
    infos.mapNotNull { element ->
        val info = element.jsonObject
        val currency = info["currency"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val total = info["total_balance"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
        Balance(currency, total, available)
    }.maxByOrNull { it.total }
}.getOrNull()

data class Rates(val usdRub: Double, val cnyRub: Double?)

data class Money(val amount: Double, val currency: String)

fun convertBalance(balance: Balance, target: String, rates: Rates?): Money? {
    if (target == balance.currency) return Money(balance.total, target)
    val usdRub = rates?.usdRub ?: return null
    val cnyRub = rates.cnyRub ?: return null
    return when {
        balance.currency == "CNY" && target == "RUB" -> Money(balance.total * cnyRub, "RUB")
        balance.currency == "CNY" && target == "USD" -> Money(balance.total * cnyRub / usdRub, "USD")
        else -> null
    }
}

fun convertUsd(cost: Double, target: String, rates: Rates?): Money? {
    if (target == "USD") return Money(cost, "USD")
    val usdRub = rates?.usdRub ?: return null
    return when (target) {
        "RUB" -> Money(cost * usdRub, "RUB")
        "CNY" -> rates.cnyRub?.let { Money(cost * usdRub / it, "CNY") }
        else -> null
    }
}

fun parseCbrRates(json: String): Rates? = runCatching {
    val valute = Json.parseToJsonElement(json).jsonObject["Valute"]?.jsonObject ?: return null
    val usd = valute["USD"]?.jsonObject?.get("Value")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null
    val cny = valute["CNY"]?.jsonObject?.get("Value")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
    Rates(usd, cny)
}.getOrNull()
