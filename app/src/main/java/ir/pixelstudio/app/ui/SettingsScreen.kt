package ir.pixelstudio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.LlmConfig
import ir.pixelstudio.app.core.LlmResult
import ir.pixelstudio.app.core.Provider
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings tab (root of the bottom NavBar). Every change is auto-saved; there is no save button.
 * The model list comes from the provider's live /models endpoint, so retired model names are easy to replace.
 */
@Composable
fun SettingsScreen(
    secretStore: SecretStore,
    settingsStore: SettingsStore,
    llmClient: LlmClient,
    modifier: Modifier = Modifier,
) {
    var provider by remember { mutableStateOf(Provider.fromId(settingsStore.providerId)) }
    var model by remember { mutableStateOf(settingsStore.model(provider)) }
    var baseUrl by remember { mutableStateOf(settingsStore.baseUrl(provider)) }
    var apiKey by remember { mutableStateOf(secretStore.getKey(provider)) }
    var maxTokens by remember { mutableIntStateOf(settingsStore.maxOutputTokens) }
    var maxTokensText by remember { mutableStateOf(settingsStore.maxOutputTokens.toString()) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var liveModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetching by remember { mutableStateOf(false) }
    var fetchMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun persist() {
        settingsStore.providerId = provider.id
        settingsStore.setModel(provider, model)
        settingsStore.setBaseUrl(provider, baseUrl)
        settingsStore.maxOutputTokens = maxTokens
        secretStore.setKey(provider, apiKey)
    }

    // Auto-save after a short pause (no save button, no lost edits).
    LaunchedEffect(provider, model, baseUrl, apiKey, maxTokens) {
        delay(300)
        persist()
    }

    fun selectProvider(p: Provider) {
        persist()
        provider = p
        model = settingsStore.model(p)
        baseUrl = settingsStore.baseUrl(p)
        apiKey = secretStore.getKey(p)
        testResult = null
        liveModels = emptyList()
        fetchMessage = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "تنظیمات",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 14.dp),
        )
        MutedText("مدل زبانی برای نوشتن سناریو و کد انیمیشن. تغییرها خودکار ذخیره می‌شوند.")

        MutedText("ارائه‌دهنده")
        ProviderSelector(provider = provider, enabled = !testing, onSelect = { selectProvider(it) })
        MutedText(provider.keyHint)

        OutlinedTextField(
            value = model,
            onValueChange = { model = it; testResult = null },
            label = { Text("نام مدل") },
            singleLine = true,
            enabled = !testing,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = {
                    persist()
                    fetching = true
                    fetchMessage = null
                    scope.launch {
                        val cfg = LlmConfig(provider, apiKey, model.ifBlank { "-" }, baseUrl)
                        when (val r = llmClient.listModels(cfg)) {
                            is LlmResult.Success -> {
                                liveModels = r.value
                                if (model.isBlank()) {
                                    model = r.value.firstOrNull { it.contains("flash", true) }
                                        ?: r.value.firstOrNull { it.endsWith(":free") }
                                        ?: r.value.first()
                                }
                                fetchMessage = "${faInt(r.value.size)} مدل زنده پیدا شد؛ یکی را انتخاب کنید."
                            }
                            is LlmResult.Failure -> fetchMessage = r.message
                        }
                        fetching = false
                    }
                },
                enabled = !fetching && !testing,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                if (fetching) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("دریافت فهرست مدل‌های زنده")
            }
            if (liveModels.isNotEmpty()) {
                SuggestRow(suggestions = liveModels, onPick = { model = it; testResult = null }, title = "انتخاب از ${faInt(liveModels.size)} مدل")
            }
        }
        fetchMessage?.let { MutedText(it) }

        if (liveModels.isEmpty() && provider.suggestedModels.isNotEmpty()) {
            SuggestRow(
                suggestions = provider.suggestedModels,
                onPick = { model = it; testResult = null },
                title = "پیشنهاد مدل‌ها: ${provider.suggestedModels.first()}",
            )
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; testResult = null },
                label = { Text("Base URL") },
                singleLine = true,
                enabled = !testing && provider == Provider.CUSTOM,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; testResult = null },
                label = { Text("کلید API") },
                singleLine = true,
                enabled = !testing,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = {
                    Text(
                        if (apiKey.isBlank()) "کلید ذخیره نشده است" else "ذخیره‌شده: ${SecretStore.mask(apiKey)}",
                    )
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = maxTokensText,
                onValueChange = { text ->
                    maxTokensText = text.filter { it.isDigit() }.take(5)
                    val v = maxTokensText.toIntOrNull()
                    if (v != null) maxTokens = v.coerceIn(1024, 32768)
                },
                label = { Text("سقف توکن خروجی") },
                singleLine = true,
                enabled = !testing,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = {
                    Text("بین ۱۰۲۴ تا ۳۲۷۶۸. اگر کد ناقص آمد، بیشترش کنید.")
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        LaunchedEffect(maxTokens) {
            maxTokensText = maxTokens.toString()
        }

        MutedText("کلید با EncryptedSharedPreferences و کلید Keystore رمز می‌شود و در لاگ نوشته نمی‌شود. خروجی مدل به‌صورت جریانی (streaming) خوانده می‌شود.")

        Button(
            onClick = {
                persist()
                testing = true
                testResult = null
                scope.launch {
                    val cfg = LlmConfig(provider, apiKey, model, baseUrl, maxOutputTokens = maxTokens)
                    val r = llmClient.testConnection(cfg)
                    testResult = when (r) {
                        is LlmResult.Success -> true to r.value
                        is LlmResult.Failure -> false to r.message
                    }
                    testing = false
                }
            },
            enabled = !testing,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
        ) {
            if (testing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("در حال تست…")
            } else {
                Text("تست اتصال")
            }
        }

        testResult?.let { (ok, msg) ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (ok) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        text = if (ok) "موفق" else "ناموفق",
                        fontWeight = FontWeight.SemiBold,
                        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun ProviderSelector(provider: Provider, enabled: Boolean, onSelect: (Provider) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(provider.displayName, modifier = Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Provider.entries.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p.displayName) },
                    onClick = {
                        expanded = false
                        onSelect(p)
                    },
                )
            }
        }
    }
}

@Composable
private fun SuggestRow(suggestions: List<String>, onPick: (String) -> Unit, title: String) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(title, maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            suggestions.forEach { s ->
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    DropdownMenuItem(
                        text = { Text(s) },
                        onClick = {
                            expanded = false
                            onPick(s)
                        },
                    )
                }
            }
        }
    }
}
