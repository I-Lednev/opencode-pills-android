package ai.opencode.feature.session.pills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.util.Locale

class PillsLogicTests {
    private val ru = Locale.forLanguageTag("ru-RU")

    @Test
    fun formatTokensKeepsSmallNumbers() = assertEquals("999", formatTokens(999, ru))

    @Test
    fun formatTokensCompactsThousands() = assertEquals("1,2 к", formatTokens(1234, ru))

    @Test
    fun formatTokensCompactsMillions() = assertEquals("1,2 млн", formatTokens(1_234_567, ru))

    @Test
    fun formatTokensDoesNotShowThousandK() = assertEquals("1 млн", formatTokens(999_999, ru))

    @Test
    fun formatMoneyUsesCurrencySymbol() = assertEquals("¥12,34", formatMoney(12.34, "CNY", ru))

    @Test
    fun tariffBeforeMorningPeakIsCheap() {
        val now = Instant.parse("2026-12-14T00:30:00Z")
        val tariff = tariffAt(now)
        assertEquals(TariffPeriod.Cheap, tariff.period)
        assertEquals(30 * 60L, tariff.secondsUntilChange)
    }

    @Test
    fun tariffInsidePeak() {
        val tariff = tariffAt(Instant.parse("2026-12-14T02:00:00Z"))
        assertEquals(TariffPeriod.Peak, tariff.period)
        assertEquals(2 * 3600L, tariff.secondsUntilChange)
    }

    @Test
    fun tariffWeekendIsCheapUntilMonday() {
        val tariff = tariffAt(Instant.parse("2026-12-19T12:00:00Z"))
        assertEquals(TariffPeriod.Cheap, tariff.period)
        assertEquals(Instant.parse("2026-12-21T01:00:00Z"), tariff.nextChangeAt)
    }

    @Test
    fun tariffChineseHolidayIsCheapAllDay() {
        val tariff = tariffAt(Instant.parse("2026-10-01T02:00:00Z"))
        assertEquals(TariffPeriod.Cheap, tariff.period)
    }

    @Test
    fun tariffCountdownSurvivesSpringFestivalGap() {
        val tariff = tariffAt(Instant.parse("2026-02-13T10:00:00Z"))
        assertEquals(TariffPeriod.Cheap, tariff.period)
        assertEquals(Instant.parse("2026-02-24T01:00:00Z"), tariff.nextChangeAt)
        assertEquals(918_000L, tariff.secondsUntilChange)
    }

    @Test
    fun tariffLabelHasNoNegativeTime() {
        val tariff = tariffAt(Instant.parse("2026-12-14T04:00:00Z"))
        assertFalse(tariffLabel(tariff, ru).contains("-"))
    }

    @Test
    fun parseBalancePicksLargest() {
        val balance = parseBalance(
            """
            {"is_available":true,"balance_infos":[
              {"currency":"USD","total_balance":"1.00"},
              {"currency":"CNY","total_balance":"12.34"}]}
            """.trimIndent(),
        )
        assertEquals("CNY", balance?.currency)
        assertEquals(12.34, balance?.total ?: 0.0, 0.001)
    }

    @Test
    fun parseBalanceRejectsInvalidJson() {
        assertNull(parseBalance("not json"))
        assertNull(parseBalance("""{"balance_infos":[]}"""))
    }

    @Test
    fun parseBalanceRejectsWrongShape() {
        assertNull(parseBalance("""{"is_available":{},"balance_infos":[]}"""))
        assertNull(parseBalance("""{"balance_infos":{"currency":"CNY"}}"""))
    }

    @Test
    fun parseCbrRates() {
        val rates = parseCbrRates(
            """{"Valute":{"USD":{"Value":79.5},"CNY":{"Value":11.2}}}""",
        )
        assertEquals(79.5, rates?.usdRub ?: 0.0, 0.001)
        assertEquals(11.2, rates?.cnyRub ?: 0.0, 0.001)
    }

    @Test
    fun parseCbrRatesWithoutCny() {
        val rates = parseCbrRates("""{"Valute":{"USD":{"Value":79.5}}}""")
        assertEquals(79.5, rates?.usdRub ?: 0.0, 0.001)
        assertNull(rates?.cnyRub)
    }

    @Test
    fun parseCbrRatesRejectsWrongShape() {
        assertNull(parseCbrRates("""{"Valute":{"USD":"x"}}"""))
        assertNull(parseCbrRates("""{"Valute":[]}"""))
    }

    @Test
    fun convertBalanceCnyToRub() {
        val money = convertBalance(Balance("CNY", 12.0, true), "RUB", Rates(80.0, 12.0))
        assertEquals(144.0, money?.amount ?: 0.0, 0.001)
        assertEquals("RUB", money?.currency)
    }

    @Test
    fun convertBalanceCnyToUsd() {
        val money = convertBalance(Balance("CNY", 12.0, true), "USD", Rates(80.0, 12.0))
        assertEquals(1.8, money?.amount ?: 0.0, 0.001)
        assertEquals("USD", money?.currency)
    }

    @Test
    fun convertBalanceNativeNeedsNoRates() {
        val money = convertBalance(Balance("CNY", 12.0, true), "CNY", null)
        assertEquals(12.0, money?.amount ?: 0.0, 0.001)
    }

    @Test
    fun convertUsdToCny() {
        val money = convertUsd(1.5, "CNY", Rates(80.0, 12.0))
        assertEquals(10.0, money?.amount ?: 0.0, 0.001)
        assertEquals("CNY", money?.currency)
    }

    @Test
    fun convertUsdToRub() {
        val money = convertUsd(1.5, "RUB", Rates(80.0, 12.0))
        assertEquals(120.0, money?.amount ?: 0.0, 0.001)
        assertEquals("RUB", money?.currency)
    }

    @Test
    fun convertUsdStaysUsdWithoutRates() {
        val money = convertUsd(1.5, "USD", null)
        assertEquals(1.5, money?.amount ?: 0.0, 0.001)
        assertEquals("USD", money?.currency)
    }

    @Test
    fun convertUsdToCnyWithoutRateFallsBack() {
        val incomplete = Rates(80.0, null)
        assertNull(convertUsd(1.5, "CNY", incomplete))
    }
}
