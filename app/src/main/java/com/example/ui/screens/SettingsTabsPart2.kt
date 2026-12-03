package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.datastore.AppLanguage
import com.example.core.datastore.ThemeMode
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.SectionCard
import com.example.ui.components.copyTextToClipboard

@Composable
fun ApiTokensTab(uiState: MainUiState, viewModel: MainViewModel) {
  val context = LocalContext.current
  val s = uiState.settings
  var tokenName by remember { mutableStateOf("") }
  var allowGet by remember { mutableStateOf(false) }
  var rateLimit by remember { mutableStateOf("60") }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!s.isPaired) {
      SectionCard {
        Text(
          text = stringResource(R.string.tokens_pair_required),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
    } else {
      SectionCard(title = stringResource(R.string.tokens_create_title)) {
        OutlinedTextField(
          value = tokenName,
          onValueChange = { tokenName = it },
          label = { Text(stringResource(R.string.tokens_name_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
          value = rateLimit,
          onValueChange = { rateLimit = it.filter(Char::isDigit) },
          label = { Text(stringResource(R.string.tokens_rate_limit)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow(
          label = stringResource(R.string.tokens_allow_get),
          subtitle = if (allowGet) stringResource(R.string.tokens_get_warning) else null,
          checked = allowGet,
          onCheckedChange = { allowGet = it },
        )
        ToggleRow(
          label = stringResource(R.string.tokens_store_opt_in),
          checked = s.storePublisherTokenOptIn,
          onCheckedChange = { viewModel.setOptInPublisherToken(it) },
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
          onClick = {
            viewModel.createToken(tokenName, allowGet, rateLimit.toIntOrNull())
            tokenName = ""
          },
          enabled = !uiState.isBusy && tokenName.isNotBlank(),
        ) {
          Text(stringResource(R.string.tokens_create_title))
        }
      }

      SectionCard(title = stringResource(R.string.tokens_masked_list_title)) {
        OutlinedButton(onClick = { viewModel.refreshTokens() }, enabled = !uiState.isBusy) {
          Icon(Icons.Filled.Refresh, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_sync))
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (uiState.tokens.isEmpty()) {
          Text(
            text = "No publisher tokens loaded yet. Tap Sync or create one above.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          uiState.tokens.forEach { t ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(t.name, fontWeight = FontWeight.SemiBold)
                Text(
                  text = "${t.maskedToken} • GET=${t.allowGet} • rate=${t.ratePerMinute ?: "default"}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = t.enabled,
                onCheckedChange = { viewModel.toggleTokenEnabled(t.id, it) },
              )
              IconButton(onClick = { viewModel.revokeToken(t.id) }) {
                Icon(Icons.Filled.Delete, contentDescription = "Revoke")
              }
            }
          }
        }
      }
    }
  }

  uiState.newlyCreatedToken?.let { created ->
    AlertDialog(
      onDismissRequest = { viewModel.dismissCreatedToken() },
      title = { Text(stringResource(R.string.tokens_reveal_once_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.tokens_reveal_once_body))
          CopyableCodeBlock(code = created.token, context = context, label = created.name)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            copyTextToClipboard(context, created.name, created.token)
            viewModel.dismissCreatedToken()
          }
        ) {
          Icon(Icons.Filled.ContentCopy, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_copy))
        }
      },
    )
  }
}

@Composable
fun StorageDataTab(uiState: MainUiState, viewModel: MainViewModel) {
  val s = uiState.settings
  var days by rememberSaveable(s.historyDays) { mutableStateOf(s.historyDays.toString()) }
  var maxItems by rememberSaveable(s.historyMaxItems) { mutableStateOf(s.historyMaxItems.toString()) }
  var cacheMib by rememberSaveable(s.cacheMib) { mutableStateOf(s.cacheMib.toString()) }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(title = stringResource(R.string.tab_storage_data)) {
      ToggleRow(
        label = stringResource(R.string.storage_auto_images),
        checked = s.autoDownloadImages,
        onCheckedChange = { viewModel.updateStoragePrefs(autoDownloadImages = it) },
      )
      ToggleRow(
        label = stringResource(R.string.storage_auto_attachments),
        checked = s.autoDownloadAttachments,
        onCheckedChange = { viewModel.updateStoragePrefs(autoDownloadAttachments = it) },
      )
      ToggleRow(
        label = stringResource(R.string.storage_wifi_only),
        checked = s.wifiOnlyDownloads,
        onCheckedChange = { viewModel.updateStoragePrefs(wifiOnlyDownloads = it) },
      )
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedTextField(
        value = days,
        onValueChange = { days = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.storage_history_days)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedTextField(
        value = maxItems,
        onValueChange = { maxItems = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.storage_history_max)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedTextField(
        value = cacheMib,
        onValueChange = { cacheMib = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.storage_cache_mib)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = {
            viewModel.updateStoragePrefs(
              historyDays = days.toIntOrNull(),
              historyMaxItems = maxItems.toIntOrNull(),
              cacheMib = cacheMib.toIntOrNull(),
            )
          }
        ) {
          Text(stringResource(R.string.action_save))
        }
        OutlinedButton(onClick = { viewModel.clearMediaCache() }) {
          Text(stringResource(R.string.storage_clear_cache))
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedButton(onClick = { viewModel.pruneOldHistory() }) {
        Text(stringResource(R.string.storage_clear_history))
      }
    }
  }
}

@Composable
fun AppearanceTab(uiState: MainUiState, viewModel: MainViewModel) {
  val s = uiState.settings
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(title = stringResource(R.string.appearance_theme)) {
      listOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
      ).forEach { (mode, label) ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(
            selected = s.themeMode == mode,
            onClick = { viewModel.setThemeMode(mode) },
          )
          Text(label, style = MaterialTheme.typography.bodyLarge)
        }
      }
    }

    SectionCard(title = stringResource(R.string.appearance_language)) {
      listOf(
        AppLanguage.SYSTEM to stringResource(R.string.lang_system),
        AppLanguage.EN to stringResource(R.string.lang_en),
        AppLanguage.FR to stringResource(R.string.lang_fr),
        AppLanguage.AR to stringResource(R.string.lang_ar),
      ).forEach { (lang, label) ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(
            selected = s.language == lang,
            onClick = { viewModel.setLanguage(lang) },
          )
          Text(label, style = MaterialTheme.typography.bodyLarge)
        }
      }
    }
  }
}
