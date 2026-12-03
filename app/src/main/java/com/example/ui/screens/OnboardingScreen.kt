package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.push.NotificationChannels
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer

@Composable
fun OnboardingScreen(
  uiState: MainUiState,
  viewModel: MainViewModel,
  onOpenGuide: () -> Unit,
  onOpenAbout: () -> Unit,
  onFinished: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var urlInput by rememberSaveable(uiState.settings.backendBaseUrl) {
    mutableStateOf(uiState.settings.backendBaseUrl)
  }
  var deviceNameInput by rememberSaveable(uiState.settings.deviceName) {
    mutableStateOf(uiState.settings.deviceName)
  }
  var pairingCodeInput by remember { mutableStateOf("") }
  var notifGranted by remember {
    mutableStateOf(NotificationChannels.hasNotificationPermission(context))
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      notifGranted = granted
    }

  Box(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Hero Banner
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(NavyPrimary, CyanAccent.copy(alpha = 0.85f))))
            .padding(20.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Image(
            painter = painterResource(R.drawable.ic_pushbridge_logo_1796306048611),
            contentDescription = stringResource(R.string.app_name),
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)),
          )
          Spacer(modifier = Modifier.width(16.dp))
          Column {
            Text(
              text = stringResource(R.string.onboarding_title),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onPrimary,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = stringResource(R.string.onboarding_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
            )
          }
        }
      }

      // Feedback banner
      uiState.statusMessage?.let { msg ->
        StatusPill(
          text = msg,
          containerColor = SuccessGreenContainer,
          contentColor = SuccessGreen,
        )
      }
      uiState.errorMessage?.let { err ->
        StatusPill(
          text = err,
          containerColor = MaterialTheme.colorScheme.errorContainer,
          contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
      }

      // Step 1: Worker Origin
      SectionCard(title = stringResource(R.string.onboarding_step_url)) {
        OutlinedTextField(
          value = urlInput,
          onValueChange = { urlInput = it },
          label = { Text(stringResource(R.string.conn_worker_url_label)) },
          placeholder = { Text(stringResource(R.string.onboarding_url_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_url_input"),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = { viewModel.testConnection(urlInput) },
            enabled = !uiState.isBusy && urlInput.isNotBlank(),
            modifier = Modifier.testTag("onboarding_test_connection_button"),
          ) {
            Text(stringResource(R.string.onboarding_test_connection))
          }
          if (uiState.settings.lastHealthOk) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = SuccessGreen,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = stringResource(R.string.onboarding_connection_ok, "1"),
                style = MaterialTheme.typography.labelMedium,
                color = SuccessGreen,
              )
            }
          }
        }
      }

      // Step 2: Device & Pairing Code
      SectionCard(title = stringResource(R.string.onboarding_step_device)) {
        OutlinedTextField(
          value = deviceNameInput,
          onValueChange = { deviceNameInput = it },
          label = { Text(stringResource(R.string.onboarding_device_name)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_device_name_input"),
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
          value = pairingCodeInput,
          onValueChange = { pairingCodeInput = it },
          label = { Text(stringResource(R.string.onboarding_pairing_code)) },
          supportingText = { Text(stringResource(R.string.onboarding_pairing_code_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_pairing_code_input"),
        )
      }

      // Step 3: Notification Permission & FCM
      SectionCard(title = stringResource(R.string.onboarding_step_permissions)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
              imageVector =
                if (notifGranted) Icons.Filled.NotificationsActive else Icons.Filled.WarningAmber,
              contentDescription = null,
              tint = if (notifGranted) SuccessGreen else MaterialTheme.colorScheme.error,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                if (notifGranted) stringResource(R.string.onboarding_notifications_granted)
                else stringResource(R.string.onboarding_notifications_denied),
              style = MaterialTheme.typography.bodyMedium,
            )
          }
          if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OutlinedButton(
              onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
              modifier = Modifier.testTag("onboarding_grant_notifications_button"),
            ) {
              Text(stringResource(R.string.onboarding_grant_notifications))
            }
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          val fcmReady = uiState.settings.fcmToken.isNotBlank()
          val maskedFcm =
            if (fcmReady) "${uiState.settings.fcmToken.take(8)}…" else ""
          Text(
            text =
              if (fcmReady) stringResource(R.string.onboarding_fcm_ready, maskedFcm)
              else stringResource(R.string.onboarding_fcm_missing),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(
            onClick = { viewModel.refreshFcmToken() },
            enabled = !uiState.isBusy,
            modifier = Modifier.testTag("onboarding_refresh_fcm_button"),
          ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.action_retry))
          }
        }
      }

      Button(
        onClick = {
          viewModel.pairDevice(urlInput, pairingCodeInput, deviceNameInput) {
            pairingCodeInput = ""
            onFinished()
          }
        },
        enabled = !uiState.isBusy && urlInput.isNotBlank() && pairingCodeInput.isNotBlank(),
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("onboarding_pair_button"),
      ) {
        if (uiState.isBusy) {
          CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(modifier = Modifier.width(8.dp))
        }
        Text(stringResource(R.string.onboarding_pair_button))
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        TextButton(
          onClick = onOpenGuide,
          modifier = Modifier.testTag("onboarding_setup_guide_button"),
        ) {
          Icon(
            Icons.AutoMirrored.Filled.HelpOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.tab_setup_guide))
        }
        TextButton(
          onClick = onOpenAbout,
          modifier = Modifier.testTag("onboarding_about_button"),
        ) {
          Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.tab_about))
        }
      }

      OutlinedButton(
        onClick = {
          viewModel.setOnboardingSkipped(true)
          onFinished()
        },
        modifier = Modifier.fillMaxWidth().testTag("onboarding_skip_button"),
      ) {
        Text(stringResource(R.string.onboarding_skip_for_now))
      }
    }
  }
}
