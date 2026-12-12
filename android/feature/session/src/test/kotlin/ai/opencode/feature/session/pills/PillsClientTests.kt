package ai.opencode.feature.session.pills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class PillsClientTests {
    @Test
    fun balanceSendsBearerAndParses() {
        var seenHeaders: Map<String, String>? = null
        val client = PillsClient { _, headers ->
            seenHeaders = headers
            """{"is_available":true,"balance_infos":[{"currency":"CNY","total_balance":"5.5"}]}"""
        }
        val balance = client.balance("sk-test")
        assertEquals("Bearer sk-test", seenHeaders?.get("Authorization"))
        assertEquals(5.5, balance?.total ?: 0.0, 0.001)
    }

    @Test
    fun ratesParsesCbr() {
        val client = PillsClient { _, _ -> """{"Valute":{"USD":{"Value":80.0},"CNY":{"Value":11.0}}}""" }
        assertEquals(80.0, client.rates()?.usdRub ?: 0.0, 0.001)
    }

    @Test
    fun fetchFailureReturnsNull() {
        val client = PillsClient { _, _ -> throw IOException("offline") }
        assertNull(client.balance("sk-test"))
        assertNull(client.rates())
    }
}
