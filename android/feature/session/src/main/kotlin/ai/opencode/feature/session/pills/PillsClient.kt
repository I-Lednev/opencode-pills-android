package ai.opencode.feature.session.pills

import ai.opencode.core.dependencies.DependencyKey
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object PillsClientKey : DependencyKey<PillsClient> {
    override val liveValue: PillsClient = PillsClient()
    override val testValue: PillsClient = PillsClient { _, _ ->
        throw IOException("pills network is disabled in tests")
    }
}

class PillsClient(
    private val fetch: (url: String, headers: Map<String, String>) -> String = ::httpGet,
) {
    fun balance(apiKey: String): Balance? = try {
        parseBalance(
            fetch(
                "https://api.deepseek.com/user/balance",
                mapOf("Authorization" to "Bearer $apiKey", "Accept" to "application/json"),
            ),
        )
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    fun rates(): Rates? = try {
        parseCbrRates(fetch("https://www.cbr-xml-daily.ru/daily_json.js", emptyMap()))
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

fun httpGet(url: String, headers: Map<String, String>): String {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15_000
        readTimeout = 15_000
        headers.forEach { (name, value) -> setRequestProperty(name, value) }
    }
    try {
        val code = connection.responseCode
        if (code >= 300) throw IOException("HTTP $code")
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
