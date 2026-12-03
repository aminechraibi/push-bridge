package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.Priority
import com.example.core.model.PublishRequest
import com.example.core.model.PushBridgeJson
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import java.net.URLEncoder
import kotlinx.serialization.encodeToString

private enum class BuilderLang(val label: String) {
  CURL("cURL"),
  POWERSHELL("PowerShell"),
  PYTHON("Python"),
  JS("Backend JS"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuilderScreen(
  uiState: MainUiState,
  viewModel: MainViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val origin = uiState.settings.backendBaseUrl.ifBlank { "https://pushbridge.YOUR_SUBDOMAIN.workers.dev" }
  var title by remember { mutableStateOf("Build done") }
  var subtitle by remember { mutableStateOf("PushBridge test alert") }
  var message by remember { mutableStateOf("") }
  var channel by remember(uiState.settings.defaultChannel) {
    mutableStateOf(uiState.settings.defaultChannel)
  }
  var source by remember { mutableStateOf("Android Tester") }
  var priority by remember(uiState.settings.defaultPriority) {
    mutableStateOf(uiState.settings.defaultPriority)
  }
  var tokenInput by remember(uiState.settings.storePublisherTokenOptIn) {
    mutableStateOf(viewModel.getStoredPublisherToken().orEmpty())
  }
  var lang by remember { mutableStateOf(BuilderLang.CURL) }

  val payload =
    remember(title, subtitle, message, channel, source, priority) {
      PublishRequest(
        title = title.ifBlank { "Test" },
        subtitle = subtitle.takeIf { it.isNotBlank() },
        message = message.takeIf { it.isNotBlank() },
        channel = channel.takeIf { it.isNotBlank() },
        source = source.takeIf { it.isNotBlank() },
        priority = priority.wireValue,
      )
    }

  val jsonBody = remember(payload) { PushBridgeJson.instance.encodeToString(payload) }

  val snippet =
    remember(origin, jsonBody, lang, title, subtitle) {
      when (lang) {
        BuilderLang.CURL ->
          """
          curl -X POST '$origin/v1/send' \
            -H 'Authorization: Bearer YOUR_TOKEN' \
            -H 'Content-Type: application/json' \
            -d '$jsonBody'
          """.trimIndent()
        BuilderLang.POWERSHELL ->
          """
          Invoke-RestMethod -Method Post -Uri '$origin/v1/send' `
            -Headers @{ Authorization = 'Bearer YOUR_TOKEN' } `
            -ContentType 'application/json' `
            -Body '$jsonBody'
          """.trimIndent()
        BuilderLang.PYTHON ->
          """
          import requests
          requests.post(
              "$origin/v1/send",
              headers={"Authorization": "Bearer YOUR_TOKEN"},
              json=$jsonBody,
              timeout=15,
          )
          """.trimIndent()
        BuilderLang.JS ->
          """
          // Trusted backend JS only — never embed pb_ tokens in browser JS
          await fetch("$origin/v1/send", {
            method: "POST",
            headers: {
              "Authorization": "Bearer YOUR_TOKEN",
              "Content-Type": "application/json",
            },
            body: JSON.stringify($jsonBody),
          });
          """.trimIndent()
      }
    }

  val getExample =
    remember(origin, title, subtitle, priority) {
      val encTitle = URLEncoder.encode(title.ifBlank { "Test" }, "UTF-8").replace("+", "%20")
      val encSub = URLEncoder.encode(subtitle, "UTF-8").replace("+", "%20")
      "$origin/v1/send?token=YOUR_TOKEN&title=$encTitle&subtitle=$encSub&priority=${priority.wireValue}"
    }

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(title = { Text(stringResource(R.string.nav_builder), fontWeight = FontWeight.Bold) })
    Box(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        uiState.statusMessage?.let {
          StatusPill(text = it, containerColor = SuccessGreenContainer, contentColor = SuccessGreen)
        }
        uiState.errorMessage?.let {
          StatusPill(
            text = it,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
          )
        }

        SectionCard(title = "POST /v1/send") {
          OutlinedTextField(
            value = tokenInput,
            onValueChange = { tokenInput = it },
            label = { Text("Publisher token (pb_...)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("builder_token_input"),
          )
          Spacer(modifier = Modifier.height(8.dp))
          OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(150) },
            label = { Text("title * (1–150)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("builder_title_input"),
          )
          Spacer(modifier = Modifier.height(8.dp))
          OutlinedTextField(
            value = subtitle,
            onValueChange = { subtitle = it.take(500) },
            label = { Text("subtitle") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Spacer(modifier = Modifier.height(8.dp))
          OutlinedTextField(
            value = message,
            onValueChange = { message = it.take(4000) },
            label = { Text("message") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = channel,
              onValueChange = { channel = it },
              label = { Text("channel") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = source,
              onValueChange = { source = it },
              label = { Text("source") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Priority.entries.forEach { p ->
              FilterChip(
                selected = priority == p,
                onClick = { priority = p },
                label = { Text(p.wireValue) },
              )
            }
          }
          Spacer(modifier = Modifier.height(12.dp))
          Button(
            onClick = { viewModel.sendTestNotification(tokenInput, payload) },
            enabled = !uiState.isBusy && title.isNotBlank() && tokenInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().testTag("builder_send_button"),
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Test Send (POST /v1/send)")
          }
        }

        SectionCard(title = "Redacted Examples (Replace YOUR_TOKEN)") {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            BuilderLang.entries.forEach { b ->
              FilterChip(
                selected = lang == b,
                onClick = { lang = b },
                label = { Text(b.label) },
              )
            }
          }
          Spacer(modifier = Modifier.height(8.dp))
          CopyableCodeBlock(code = snippet, context = context, label = lang.label)
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "GET (only when allow_get=true; avoid on untrusted networks):",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(4.dp))
          CopyableCodeBlock(code = getExample, context = context, label = "GET URL")
        }
      }
    }
  }
}
