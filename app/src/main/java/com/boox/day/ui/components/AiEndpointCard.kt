package com.boox.day.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.boox.day.api.AiEndpoint
import com.boox.day.api.AiEndpointSettings
import com.boox.day.api.AiJob
import com.boox.day.api.AiProvider
import com.boox.day.api.ModelConfigProvider
import com.boox.day.ui.theme.EInkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where AI requests go (Dec 2026, [AiEndpoint]): OpenRouter, with the key and model cards below it,
 * or the user's own OpenAI-compatible endpoint, set up here: its address, key, and a model for
 * every job or per job, with the models BooxDay itself uses as suggestions.
 */
@Composable
fun AiEndpointCard() {
    val context = LocalContext.current
    val settings = AiEndpoint.settings
    fun change(new: AiEndpointSettings) = AiEndpoint.save(context, new)

    SettingCard(
        title = "AI Provider",
        description = "Where BooxDay sends AI requests: OpenRouter, or your own server or account that " +
            "works like OpenAI's API (OpenAI, a LiteLLM proxy, a hosted Ollama…)."
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(EInkTheme.Global.spacingSmall)) {
            RadioOption(
                label = "OpenRouter",
                isSelected = settings.provider == AiProvider.OPENROUTER,
                onClick = { change(settings.copy(provider = AiProvider.OPENROUTER)) }
            )
            RadioOption(
                label = "My own endpoint (OpenAI-compatible)",
                isSelected = settings.provider == AiProvider.CUSTOM,
                onClick = { change(settings.copy(provider = AiProvider.CUSTOM)) }
            )
            if (settings.provider == AiProvider.CUSTOM) CustomEndpoint(settings, ::change)
        }
    }
}

@Composable
private fun CustomEndpoint(settings: AiEndpointSettings, change: (AiEndpointSettings) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    EndpointField("Address", settings.baseUrl, "https://api.openai.com/v1") { change(settings.copy(baseUrl = it)) }
    Note(
        AiEndpointSettings.chatUrl(settings.baseUrl)?.let { "Requests go to $it" }
            ?: "An https address, as your provider gives it (ending in /v1 for most)."
    )

    // The key is saved on Save (encrypted storage can be slow), and never shown again
    var typedKey by remember { mutableStateOf("") }
    var keyStatus by remember { mutableStateOf<String?>(null) }
    val hasKey = AiEndpoint.customKey != null
    EndpointField("API key", typedKey, if (hasKey) "Saved (type to replace)" else "None", secret = true) { typedKey = it }
    Row(horizontalArrangement = Arrangement.spacedBy(EInkTheme.Global.spacing)) {
        EinkSecondaryButton(
            text = "Save Key",
            onClick = {
                val key = typedKey
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { AiEndpoint.saveKey(context, key) }
                    keyStatus = if (saved) null else "The key couldn't be saved on this tablet."
                    if (saved) typedKey = ""
                }
            },
            width = 130.dp
        )
        if (hasKey) {
            EinkSecondaryButton(
                text = "Remove Key",
                onClick = { scope.launch { withContext(Dispatchers.IO) { AiEndpoint.saveKey(context, null) } } },
                width = 150.dp
            )
        }
    }
    Note(keyStatus ?: "Leave it empty for a server that needs no key.")

    EndpointField("Model for every job", settings.model, "e.g. gpt-5-mini") { change(settings.copy(model = it)) }
    Note(
        "BooxDay is tested with the models suggested below, on OpenRouter. Another model may give " +
            "different or weaker results, or no answer at all. A job can have its own model; empty uses the one above."
    )
    AiJob.entries.forEach { job ->
        EndpointField("${job.label} (optional)", settings.jobModels[job].orEmpty(), settings.model.ifBlank { "Model" }) {
            change(settings.copy(jobModels = settings.jobModels + (job to it)))
        }
        Note("${needs(job)} Suggested: ${suggested(job)}.")
    }
}

/** What a model must do for [job], in words. */
private fun needs(job: AiJob): String = when (job.requiredInput) {
    "image" -> "Reads pictures and answers in JSON."
    "audio" -> "Takes audio and answers in JSON."
    else -> "Answers in JSON."
}

/** BooxDay's own models for [job], by name: the ones it was tested with. */
private fun suggested(job: AiJob): String =
    ModelConfigProvider.defaultChain(job, freeOnly = false).joinToString { it.name.ifBlank { it.id } }

@Composable
private fun Note(text: String) {
    Text(text = text, fontSize = EInkTheme.Typography.bodySmall, color = EInkTheme.Colors.darkGray)
}

/** A labelled one-line field, as in the Daily notes card. */
@Composable
private fun EndpointField(label: String, value: String, hint: String, secret: Boolean = false, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = EInkTheme.TextField.labelFontSize, fontWeight = FontWeight.Medium, color = EInkTheme.TextField.labelColor)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(EInkTheme.Global.touchTarget)
                .border(1.dp, EInkTheme.Colors.darkGray)
                .background(EInkTheme.Colors.white)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary),
                singleLine = true,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri,
                    autoCorrectEnabled = false
                ),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(hint, fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.gray)
                    inner()
                }
            )
        }
    }
}
