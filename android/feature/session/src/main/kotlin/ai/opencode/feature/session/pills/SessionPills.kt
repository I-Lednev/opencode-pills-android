package ai.opencode.feature.session.pills

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.store.StoreOf
import ai.opencode.core.store.observe
import ai.opencode.core.ui.OpenCodeAlertDialog
import ai.opencode.core.ui.OpenCodeShape
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.openCodeTapTarget
import ai.opencode.core.R as CoreR
import ai.opencode.feature.session.SessionFeature.Action
import ai.opencode.feature.session.SessionFeature.State
import ai.opencode.feature.session.sessionCost
import ai.opencode.feature.session.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant

private const val PREFS = "pills"
private const val KEY_API_KEY = "deepseek_api_key"
private const val KEY_CURRENCY = "display_currency"

@Immutable
private data class PillsModel(val cost: Double?, val tokens: Long?)

@Composable
internal fun SessionPills(store: StoreOf<State, Action>, modifier: Modifier = Modifier) {
    val model by store.observe { PillsModel(it.sessionCost, it.session?.tokens?.total) }
    val context = LocalContext.current
    val client = remember { dependency(PillsClientKey) }

    var apiKey by remember { mutableStateOf<String?>(null) }
    var currency by remember { mutableStateOf("CNY") }
    var balance by remember { mutableStateOf<Balance?>(null) }
    var rates by remember { mutableStateOf<Rates?>(null) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val stored = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            prefs.getString(KEY_API_KEY, null) to prefs.getString(KEY_CURRENCY, "CNY")
        }
        apiKey = stored.first
        currency = stored.second ?: "CNY"
        withContext(Dispatchers.IO) { client.rates() }?.let { rates = it }
    }
    LaunchedEffect(apiKey) {
        balance = null
        apiKey?.let { key ->
            withContext(Dispatchers.IO) { client.balance(key) }?.let { balance = it }
        }
    }
    LaunchedEffect(refreshTick) {
        if (refreshTick == 0) return@LaunchedEffect
        withContext(Dispatchers.IO) { client.rates() }?.let { rates = it }
        apiKey?.let { key ->
            withContext(Dispatchers.IO) { client.balance(key) }?.let { balance = it }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10 * 60_000)
            refreshTick++
        }
    }

    fun saveKey(value: String) {
        val key = value.trim()
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .apply { if (key.isEmpty()) remove(KEY_API_KEY) else putString(KEY_API_KEY, key) }
            .apply()
        apiKey = key.ifEmpty { null }
    }

    fun cycleCurrency() {
        currency = when (currency) {
            "CNY" -> "RUB"
            "RUB" -> "USD"
            else -> "CNY"
        }
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .putString(KEY_CURRENCY, currency)
            .apply()
    }

    val unknown = stringResource(R.string.session_pills_unknown)
    val balanceText = balance?.let { value ->
        convertBalance(value, currency, rates)?.let { formatMoney(it.amount, it.currency) }
            ?: formatMoney(value.total, value.currency)
    } ?: unknown
    val spendText = model.cost?.let { value ->
        convertUsd(value, currency, rates)?.let { formatMoney(it.amount, it.currency) }
            ?: formatMoney(value, "USD")
    } ?: unknown
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill(
            text = "${stringResource(R.string.session_pills_balance)} $balanceText",
            onClick = { showKeyDialog = true },
        )
        Pill(
            text = "${stringResource(R.string.session_pills_spend)} $spendText",
            onClick = { cycleCurrency() },
        )
        Pill(
            text = "${stringResource(R.string.session_pills_tokens)} " +
                (model.tokens?.let { formatTokens(it) } ?: unknown),
        )
        TariffPill()
        Pill(
            text = "${stringResource(R.string.session_pills_cbr)} " +
                (rates?.let { formatMoney(it.usdRub, "RUB") } ?: unknown),
            onClick = { refreshTick++ },
        )
    }

    if (showKeyDialog) {
        var draft by rememberSaveable { mutableStateOf(apiKey.orEmpty()) }
        OpenCodeAlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text(stringResource(R.string.session_pills_key_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.session_pills_key_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = {
                        val typed = draft.trim()
                        if (typed == apiKey.orEmpty()) refreshTick++ else saveKey(draft)
                    }) { Text(stringResource(R.string.session_pills_key_refresh)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    saveKey(draft)
                    showKeyDialog = false
                }) { Text(stringResource(R.string.session_pills_key_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showKeyDialog = false }) {
                    Text(stringResource(CoreR.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun TariffPill() {
    var now by remember { mutableStateOf(Instant.now()) }
    var tariff by remember { mutableStateOf(tariffAt(now)) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            if (!now.isBefore(tariff.nextChangeAt)) tariff = tariffAt(now)
            delay(1_000)
        }
    }
    val remaining = Tariff(
        period = tariff.period,
        secondsUntilChange = Duration.between(now, tariff.nextChangeAt).seconds.coerceAtLeast(0),
        nextChangeAt = tariff.nextChangeAt,
    )
    Pill(text = tariffLabel(remaining))
}

@Composable
private fun Pill(text: String, onClick: (() -> Unit)? = null) {
    val colors = OpenCodeTheme.colors
    Surface(
        shape = OpenCodeShape.control,
        color = colors.text.copy(alpha = if (colors.isDark) 0.12f else 0.06f),
        contentColor = colors.text,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick).openCodeTapTarget() else Modifier,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
