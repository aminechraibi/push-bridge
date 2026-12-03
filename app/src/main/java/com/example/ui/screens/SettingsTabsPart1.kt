package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.ApiConstants
import com.example.core.model.Priority
import com.example.push.NotificationChannels
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.components.copyTextToClipboard
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import kotlinx.coroutines.launch

@Composable
fun ConnectionTab(uiState: MainUiState, viewModel: MainViewModel) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var urlInput by rememberSaveable(uiState.settings.backendBaseUrl) {
    mutableStateOf(uiState.settings.backendBaseUrl)
  }
  var connectTimeout by rememberSaveable(uiState.settings.connectTimeoutSeconds) {
    mutableStateOf(uiState.settings.connectTimeoutSeconds.toString())
  }
  var readTimeout by rememberSaveable(uiState.settings.readTimeoutSeconds) {
    mutableStateOf(uiState.settings.readTimeoutSeconds.toString())
  }
  var showHostChangeConfirm by remember { mutableStateOf(false) }

  val s = uiState.settings
  val fb = uiState.firebaseDiagnostics

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(title = stringResource(R.string.conn_worker_url_label)) {
      OutlinedTextField(
        value = urlInput,
        onValueChange = { urlInput = it },
        label = { Text(stringResource(R.string.conn_worker_url_label)) },
        placeholder = { Text(stringResource(R.string.onboarding_url_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("settings_worker_url_input"),
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.conn_host_change_warning),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = { viewModel.testConnection(urlInput) },
          enabled = !uiState.isBusy && urlInput.isNotBlank(),
          modifier = Modifier.testTag("settings_test_connection_button"),
        ) {
          Text(stringResource(R.string.onboarding_test_connection))
        }
        OutlinedButton(
          onClick = {
            if (s.isPaired && s.backendBaseUrl.isNotBlank() && s.backendBaseUrl != urlInput.trim().trimEnd('/')) {
              showHostChangeConfirm = true
            } else {
              viewModel.saveBackendUrlOnly(urlInput)
            }
          },
          enabled = urlInput.isNotBlank(),
        ) {
          Text(stringResource(R.string.action_save))
        }
      }
    }

    SectionCard(title = stringResource(R.string.tab_connection)) {
      DiagRow(stringResource(R.string.conn_api_version), "v${ApiConstants.API_VERSION}")
      DiagRow(
        stringResource(R.string.conn_pairing_state),
        if (s.isPaired) stringResource(R.string.pairing_status_paired)
        else stringResource(R.string.pairing_status_unpaired),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        DiagRow(stringResource(R.string.conn_device_id), s.deviceId.ifBlank { "—" }, modifier = Modifier.weight(1f))
        if (s.deviceId.isNotBlank()) {
          IconButton(onClick = { copyTextToClipboard(context, "Device ID", s.deviceId) }) {
            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_copy))
          }
        }
      }
      val maskedFcm =
        if (s.fcmToken.length > 10) "${s.fcmToken.take(6)}…${s.fcmToken.takeLast(4)}"
        else if (s.fcmToken.isNotBlank()) "••••"
        else "Not registered"
      DiagRow(stringResource(R.string.conn_fcm_status), "$maskedFcm (pending=${s.pendingFcmSync})")
      DiagRow(stringResource(R.string.conn_last_sync), s.lastSyncAt.ifBlank { "Never" })
      DiagRow(stringResource(R.string.conn_last_error), s.lastError.ifBlank { "None" })
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedButton(
        onClick = {
          scope.launch {
            val text = viewModel.buildRedactedDiagnostics()
            copyTextToClipboard(context, "PushBridge Diagnostics", text)
          }
        },
        modifier = Modifier.testTag("settings_copy_diagnostics_button"),
      ) {
        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.conn_copy_diagnostics))
      }
    }

    SectionCard(title = stringResource(R.string.conn_timeouts)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = connectTimeout,
          onValueChange = { connectTimeout = it.filter(Char::isDigit) },
          label = { Text(stringResource(R.string.conn_connect_timeout)) },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
          value = readTimeout,
          onValueChange = { readTimeout = it.filter(Char::isDigit) },
          label = { Text(stringResource(R.string.conn_read_timeout)) },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedButton(
        onClick = {
          viewModel.updateTimeouts(
            connectTimeout.toIntOrNull() ?: 10,
            readTimeout.toIntOrNull() ?: 20,
          )
        }
      ) {
        Text(stringResource(R.string.action_save))
      }
    }

    SectionCard(title = stringResource(R.string.conn_endpoints_title)) {
      val base = s.backendBaseUrl.ifBlank { "https://pushbridge.YOUR_SUBDOMAIN.workers.dev" }
      listOf(
        "GET $base${ApiConstants.ENDPOINT_HEALTH}",
        "POST $base${ApiConstants.ENDPOINT_PAIR}",
        "PATCH/DELETE $base${ApiConstants.ENDPOINT_DEVICE_ME}",
        "GET/POST $base${ApiConstants.ENDPOINT_TOKENS}",
        "POST/GET $base${ApiConstants.ENDPOINT_SEND}",
        "GET $base${ApiConstants.ENDPOINT_MESSAGES}",
      ).forEach { ep ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = ep,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = { copyTextToClipboard(context, "Endpoint", ep) }) {
            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_copy))
          }
        }
      }
    }

    SectionCard(title = stringResource(R.string.conn_firebase_diagnostics)) {
      DiagRow("Configured", if (fb.isConfigured) "Yes (google-services.json)" else "Missing google-services.json")
      DiagRow("Project ID", fb.projectId.ifBlank { "—" })
      DiagRow("Sender ID", fb.senderId.ifBlank { "—" })
      DiagRow("App ID", fb.applicationId.ifBlank { "—" })
      DiagRow("API Key (masked)", fb.maskedApiKey.ifBlank { "—" })
    }
  }

  if (showHostChangeConfirm) {
    AlertDialog(
      onDismissRequest = { showHostChangeConfirm = false },
      title = { Text("Change Worker Host?") },
      text = { Text(stringResource(R.string.conn_host_change_warning)) },
      confirmButton = {
        Button(
          onClick = {
            showHostChangeConfirm = false
            viewModel.saveBackendUrlOnly(urlInput)
          }
        ) {
          Text(stringResource(R.string.action_save))
        }
      },
      dismissButton = {
        TextButton(onClick = { showHostChangeConfirm = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
fun DevicePairingTab(uiState: MainUiState, viewModel: MainViewModel) {
  val s = uiState.settings
  var deviceName by rememberSaveable(s.deviceName) { mutableStateOf(s.deviceName) }
  var pairingCode by remember { mutableStateOf("") }
  var showUnpairConfirm by remember { mutableStateOf(false) }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(title = stringResource(R.string.tab_device_pairing)) {
      StatusPill(
        text =
          if (s.isPaired) "${stringResource(R.string.pairing_status_paired)} • ${s.deviceId}"
          else stringResource(R.string.pairing_status_unpaired),
        containerColor =
          if (s.isPaired) SuccessGreenContainer else MaterialTheme.colorScheme.surfaceVariant,
        contentColor =
          if (s.isPaired) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(10.dp))
      OutlinedTextField(
        value = deviceName,
        onValueChange = { deviceName = it },
        label = { Text(stringResource(R.string.onboarding_device_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(8.dp))
      if (s.isPaired) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = { viewModel.updateDeviceName(deviceName) },
            enabled = !uiState.isBusy && deviceName.isNotBlank(),
          ) {
            Text(stringResource(R.string.device_update_name))
          }
          OutlinedButton(
            onClick = { viewModel.refreshFcmToken() },
            enabled = !uiState.isBusy,
          ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.device_sync_fcm))
          }
        }
      } else {
        OutlinedTextField(
          value = pairingCode,
          onValueChange = { pairingCode = it },
          label = { Text(stringResource(R.string.onboarding_pairing_code)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(
          onClick = {
            viewModel.pairDevice(s.backendBaseUrl, pairingCode, deviceName) { pairingCode = "" }
          },
          enabled = !uiState.isBusy && s.backendBaseUrl.isNotBlank() && pairingCode.isNotBlank(),
        ) {
          Text(stringResource(R.string.onboarding_pair_button))
        }
      }
    }

    if (s.isPaired) {
      SectionCard(title = stringResource(R.string.device_unpair)) {
        Button(
          onClick = { showUnpairConfirm = true },
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError,
            ),
          modifier = Modifier.testTag("settings_unpair_button"),
        ) {
          Icon(Icons.Filled.DeleteForever, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.device_unpair))
        }
      }
    }
  }

  if (showUnpairConfirm) {
    AlertDialog(
      onDismissRequest = { showUnpairConfirm = false },
      title = { Text(stringResource(R.string.device_unpair_confirm_title)) },
      text = { Text(stringResource(R.string.device_unpair_confirm_body)) },
      confirmButton = {
        Button(
          onClick = {
            showUnpairConfirm = false
            viewModel.unpairDevice(forceLocalWipe = false)
          }
        ) {
          Text(stringResource(R.string.device_unpair))
        }
      },
      dismissButton = {
        TextButton(onClick = { showUnpairConfirm = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  if (uiState.showOfflineUnpairDialog) {
    AlertDialog(
      onDismissRequest = { viewModel.dismissOfflineUnpairDialog() },
      title = { Text(stringResource(R.string.device_unpair)) },
      text = { Text(stringResource(R.string.device_unpair_offline_warning)) },
      confirmButton = {
        Button(onClick = { viewModel.unpairDevice(forceLocalWipe = true) }) {
          Text(stringResource(R.string.device_wipe_local))
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.dismissOfflineUnpairDialog() }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
fun NotificationsTab(
  uiState: MainUiState,
  viewModel: MainViewModel,
  onOpenSystemChannelSettings: () -> Unit,
) {
  val s = uiState.settings
  var quietStart by rememberSaveable(s.quietStart) { mutableStateOf(s.quietStart) }
  var quietEnd by rememberSaveable(s.quietEnd) { mutableStateOf(s.quietEnd) }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(title = stringResource(R.string.notif_channels_title)) {
      NotificationChannels.allSpecs.forEach { spec ->
        DiagRow(spec.name, "${spec.id} • ${spec.description}")
      }
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedButton(onClick = onOpenSystemChannelSettings) {
        Text(stringResource(R.string.notif_open_system_settings))
      }
    }

    SectionCard(title = stringResource(R.string.notif_default_priority)) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Priority.entries.forEach { p ->
          OutlinedButton(
            onClick = { viewModel.updateNotificationPrefs(defaultPriority = p) },
            enabled = s.defaultPriority != p,
          ) {
            Text(p.wireValue)
          }
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
      ToggleRow(
        label = stringResource(R.string.notif_sound),
        checked = s.soundEnabled,
        onCheckedChange = { viewModel.updateNotificationPrefs(soundEnabled = it) },
      )
      ToggleRow(
        label = stringResource(R.string.notif_vibration),
        checked = s.vibrationEnabled,
        onCheckedChange = { viewModel.updateNotificationPrefs(vibrationEnabled = it) },
      )
      ToggleRow(
        label = stringResource(R.string.notif_lockscreen_privacy),
        subtitle = stringResource(R.string.notif_lockscreen_privacy_desc),
        checked = s.showSensitiveOnLockScreen,
        onCheckedChange = { viewModel.updateNotificationPrefs(showSensitiveOnLockScreen = it) },
      )
    }

    SectionCard(title = stringResource(R.string.notif_quiet_hours)) {
      ToggleRow(
        label = stringResource(R.string.notif_quiet_hours),
        subtitle = stringResource(R.string.notif_quiet_hours_desc),
        checked = s.quietHoursEnabled,
        onCheckedChange = { viewModel.updateNotificationPrefs(quietHoursEnabled = it) },
      )
      if (s.quietHoursEnabled) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = quietStart,
            onValueChange = { quietStart = it },
            label = { Text(stringResource(R.string.notif_quiet_start)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = quietEnd,
            onValueChange = { quietEnd = it },
            label = { Text(stringResource(R.string.notif_quiet_end)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
          onClick = { viewModel.updateNotificationPrefs(quietStart = quietStart, quietEnd = quietEnd) }
        ) {
          Text(stringResource(R.string.action_save))
        }
      }
    }
  }
}

@Composable
internal fun DiagRow(label: String, value: String, modifier: Modifier = Modifier) {
  Column(modifier = modifier.padding(vertical = 3.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
internal fun ToggleRow(
  label: String,
  subtitle: String? = null,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.bodyMedium)
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Spacer(modifier = Modifier.width(8.dp))
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
