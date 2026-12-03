package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.StatusPill
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer

enum class SettingsTabItem(val index: Int, val labelRes: Int, val icon: ImageVector, val testTag: String) {
  CONNECTION(0, R.string.tab_connection, Icons.Filled.CloudQueue, "settings_tab_connection"),
  DEVICE(1, R.string.tab_device_pairing, Icons.Filled.PhoneAndroid, "settings_tab_device"),
  NOTIFICATIONS(2, R.string.tab_notifications, Icons.Filled.Notifications, "settings_tab_notifications"),
  API_TOKENS(3, R.string.tab_api_tokens, Icons.Filled.Key, "settings_tab_tokens"),
  STORAGE(4, R.string.tab_storage_data, Icons.Filled.Storage, "settings_tab_storage"),
  APPEARANCE(5, R.string.tab_appearance, Icons.Filled.Palette, "settings_tab_appearance"),
  SETUP_GUIDE(6, R.string.tab_setup_guide, Icons.AutoMirrored.Filled.HelpOutline, "settings_tab_guide"),
  ABOUT(7, R.string.tab_about, Icons.Filled.Info, "settings_tab_about"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  uiState: MainUiState,
  viewModel: MainViewModel,
  initialTab: Int = 0,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 7)) }

  LaunchedEffect(initialTab) {
    if (initialTab in 0..7) {
      selectedTab = initialTab
    }
  }

  val openAndroidNotifSettings: () -> Unit = {
    val intent =
      Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(intent) }
  }

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) }
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val isWide = maxWidth >= 700.dp
      if (isWide) {
        Row(modifier = Modifier.fillMaxSize()) {
          Column(
            modifier =
              Modifier.width(240.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            SettingsTabItem.entries.forEach { tab ->
              NavigationDrawerItem(
                selected = selectedTab == tab.index,
                onClick = { selectedTab = tab.index },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.labelRes)) },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
          VerticalDivider()
          Box(
            modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
          ) {
            SettingsTabBody(
              selectedTab = selectedTab,
              uiState = uiState,
              viewModel = viewModel,
              onSelectTab = { selectedTab = it },
              onOpenAndroidNotifSettings = openAndroidNotifSettings,
            )
          }
        }
      } else {
        Column(modifier = Modifier.fillMaxSize()) {
          ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 12.dp,
          ) {
            SettingsTabItem.entries.forEach { tab ->
              Tab(
                selected = selectedTab == tab.index,
                onClick = { selectedTab = tab.index },
                text = { Text(stringResource(tab.labelRes)) },
                icon = { Icon(tab.icon, contentDescription = null) },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
          Box(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
          ) {
            SettingsTabBody(
              selectedTab = selectedTab,
              uiState = uiState,
              viewModel = viewModel,
              onSelectTab = { selectedTab = it },
              onOpenAndroidNotifSettings = openAndroidNotifSettings,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsTabBody(
  selectedTab: Int,
  uiState: MainUiState,
  viewModel: MainViewModel,
  onSelectTab: (Int) -> Unit,
  onOpenAndroidNotifSettings: () -> Unit,
) {
  Column(
    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    uiState.statusMessage?.let { msg ->
      StatusPill(text = msg, containerColor = SuccessGreenContainer, contentColor = SuccessGreen)
    }
    uiState.errorMessage?.let { err ->
      StatusPill(
        text = err,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
      )
    }

    when (selectedTab) {
      SettingsTabItem.CONNECTION.index -> ConnectionTab(uiState, viewModel)
      SettingsTabItem.DEVICE.index -> DevicePairingTab(uiState, viewModel)
      SettingsTabItem.NOTIFICATIONS.index ->
        NotificationsTab(uiState, viewModel, onOpenAndroidNotifSettings)
      SettingsTabItem.API_TOKENS.index -> ApiTokensTab(uiState, viewModel)
      SettingsTabItem.STORAGE.index -> StorageDataTab(uiState, viewModel)
      SettingsTabItem.APPEARANCE.index -> AppearanceTab(uiState, viewModel)
      SettingsTabItem.SETUP_GUIDE.index ->
        SetupGuideTab(uiState, viewModel, onSelectTab, onOpenAndroidNotifSettings)
      SettingsTabItem.ABOUT.index -> AboutTab()
    }
    Spacer(modifier = Modifier.height(16.dp))
  }
}
