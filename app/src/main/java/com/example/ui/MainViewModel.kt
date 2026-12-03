package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.datastore.AppLanguage
import com.example.core.datastore.PushBridgeSettings
import com.example.core.datastore.ThemeMode
import com.example.core.db.MessageEntity
import com.example.core.db.TokenSummaryEntity
import com.example.core.firebase.FirebaseDiagnostics
import com.example.core.model.Priority
import com.example.core.model.PublishRequest
import com.example.core.model.ReceiptEventType
import com.example.core.model.TokenCreate
import com.example.core.model.TokenCreated
import com.example.core.model.TokenPatch
import com.example.core.network.ApiResult
import com.example.core.repository.PushBridgeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
  val settings: PushBridgeSettings = PushBridgeSettings(),
  val messages: List<MessageEntity> = emptyList(),
  val unreadCount: Int = 0,
  val tokens: List<TokenSummaryEntity> = emptyList(),
  val firebaseDiagnostics: FirebaseDiagnostics =
    FirebaseDiagnostics(false, "", "", "", ""),
  val isBusy: Boolean = false,
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val newlyCreatedToken: TokenCreated? = null,
  val showOfflineUnpairDialog: Boolean = false,
  val diagnosticsText: String = "",
)

private data class TransientState(
  val isBusy: Boolean = false,
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val newlyCreatedToken: TokenCreated? = null,
  val showOfflineUnpairDialog: Boolean = false,
  val diagnosticsText: String = "",
)

class MainViewModel(private val repository: PushBridgeRepository) : ViewModel() {
  private val transient = MutableStateFlow(TransientState())

  val uiState: StateFlow<MainUiState> =
    combine(
        repository.settingsFlow,
        repository.messagesFlow,
        repository.unreadCountFlow,
        repository.tokensFlow,
        transient,
      ) { settings, messages, unread, tokens, tr ->
        MainUiState(
          settings = settings,
          messages = messages,
          unreadCount = unread,
          tokens = tokens,
          firebaseDiagnostics = repository.getFirebaseDiagnostics(),
          isBusy = tr.isBusy,
          statusMessage = tr.statusMessage,
          errorMessage = tr.errorMessage,
          newlyCreatedToken = tr.newlyCreatedToken,
          showOfflineUnpairDialog = tr.showOfflineUnpairDialog,
          diagnosticsText = tr.diagnosticsText,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(firebaseDiagnostics = repository.getFirebaseDiagnostics()),
      )

  init {
    viewModelScope.launch {
      repository.settingsStore.getOrCreateInstallationId()
      repository.refreshFcmToken()
    }
  }

  fun clearFeedback() {
    transient.update { it.copy(statusMessage = null, errorMessage = null) }
  }

  fun dismissCreatedToken() {
    transient.update { it.copy(newlyCreatedToken = null) }
  }

  fun dismissOfflineUnpairDialog() {
    transient.update { it.copy(showOfflineUnpairDialog = false) }
  }

  fun testConnection(rawUrl: String) {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
      when (val res = repository.testHealth(rawUrl)) {
        is ApiResult.Success -> {
          val okText =
            if (res.data.ok) "Connected • API v${res.data.version}"
            else "Health returned ok=false (v${res.data.version})"
          transient.update { it.copy(isBusy = false, statusMessage = okText) }
        }
        is ApiResult.HttpError ->
          transient.update {
            it.copy(isBusy = false, errorMessage = "HTTP ${res.statusCode}: ${res.message}")
          }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun saveBackendUrlOnly(rawUrl: String) {
    viewModelScope.launch {
      repository
        .updateBackendUrl(rawUrl)
        .onSuccess { clean ->
          transient.update { it.copy(statusMessage = "Saved Worker origin: $clean", errorMessage = null) }
        }
        .onFailure { err ->
          transient.update { it.copy(errorMessage = err.message, statusMessage = null) }
        }
    }
  }

  fun refreshFcmToken() {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, errorMessage = null) }
      val result = repository.refreshFcmToken()
      result
        .onSuccess {
          val s = uiState.value.settings
          if (s.isPaired) {
            when (val patchRes = repository.syncDevicePatch(syncFcm = true)) {
              is ApiResult.Success ->
                transient.update { it.copy(isBusy = false, statusMessage = "FCM token refreshed & synced") }
              is ApiResult.HttpError ->
                transient.update {
                  it.copy(isBusy = false, errorMessage = "FCM refreshed locally, sync failed (${patchRes.statusCode})")
                }
              is ApiResult.NetworkError ->
                transient.update {
                  it.copy(isBusy = false, errorMessage = "FCM refreshed locally, sync pending: ${patchRes.message}")
                }
            }
          } else {
            transient.update { it.copy(isBusy = false, statusMessage = "FCM token refreshed") }
          }
        }
        .onFailure { err ->
          transient.update {
            it.copy(isBusy = false, errorMessage = err.message ?: "Unable to fetch FCM token")
          }
        }
    }
  }

  fun pairDevice(rawUrl: String, pairingCode: String, deviceName: String, onPaired: () -> Unit = {}) {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
      when (val res = repository.pairDevice(rawUrl, pairingCode, deviceName)) {
        is ApiResult.Success -> {
          transient.update {
            it.copy(isBusy = false, statusMessage = "Device paired (${res.data})")
          }
          onPaired()
        }
        is ApiResult.HttpError ->
          transient.update {
            it.copy(isBusy = false, errorMessage = "Pairing error (${res.statusCode}): ${res.message}")
          }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun updateDeviceName(name: String) {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, errorMessage = null) }
      when (val res = repository.syncDevicePatch(newName = name)) {
        is ApiResult.Success ->
          transient.update { it.copy(isBusy = false, statusMessage = "Device name updated") }
        is ApiResult.HttpError ->
          transient.update { it.copy(isBusy = false, errorMessage = "HTTP ${res.statusCode}: ${res.message}") }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun unpairDevice(forceLocalWipe: Boolean = false) {
    viewModelScope.launch {
      transient.update {
        it.copy(isBusy = true, errorMessage = null, showOfflineUnpairDialog = false)
      }
      when (val res = repository.unpairDevice(forceLocalWipe)) {
        is ApiResult.Success ->
          transient.update { it.copy(isBusy = false, statusMessage = "Device unpaired") }
        is ApiResult.HttpError ->
          transient.update {
            it.copy(
              isBusy = false,
              showOfflineUnpairDialog = true,
              errorMessage = "Remote revoke returned HTTP ${res.statusCode}: ${res.message}",
            )
          }
        is ApiResult.NetworkError ->
          transient.update {
            it.copy(
              isBusy = false,
              showOfflineUnpairDialog = true,
              errorMessage = res.message,
            )
          }
      }
    }
  }

  fun syncInbox() {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, errorMessage = null) }
      val res = repository.syncInboxPages()
      repository.flushEventOutbox()
      when (res) {
        is ApiResult.Success ->
          transient.update { it.copy(isBusy = false, statusMessage = "Synced ${res.data} message(s)") }
        is ApiResult.HttpError ->
          transient.update { it.copy(isBusy = false, errorMessage = "HTTP ${res.statusCode}: ${res.message}") }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun markOpened(messageId: String) {
    viewModelScope.launch {
      repository.queueReceiptEvent(messageId, ReceiptEventType.OPENED)
      repository.flushEventOutbox()
    }
  }

  fun acknowledgeMessage(messageId: String) {
    viewModelScope.launch {
      repository.queueReceiptEvent(messageId, ReceiptEventType.ACKNOWLEDGED)
      repository.flushEventOutbox()
      transient.update { it.copy(statusMessage = "Acknowledged") }
    }
  }

  fun toggleRead(id: String, read: Boolean) {
    viewModelScope.launch { repository.markRead(id, read) }
  }

  fun toggleArchived(id: String, archived: Boolean) {
    viewModelScope.launch { repository.markArchived(id, archived) }
  }

  fun toggleFavorite(id: String, favorite: Boolean) {
    viewModelScope.launch { repository.markFavorite(id, favorite) }
  }

  fun deleteMessage(id: String) {
    viewModelScope.launch { repository.deleteMessage(id) }
  }

  fun refreshTokens() {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, errorMessage = null) }
      when (val res = repository.refreshTokens()) {
        is ApiResult.Success -> transient.update { it.copy(isBusy = false) }
        is ApiResult.HttpError ->
          transient.update { it.copy(isBusy = false, errorMessage = "HTTP ${res.statusCode}: ${res.message}") }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun createToken(name: String, allowGet: Boolean, rateLimit: Int?) {
    viewModelScope.launch {
      val cleanName = name.trim()
      if (cleanName.isBlank()) {
        transient.update { it.copy(errorMessage = "Token name is required") }
        return@launch
      }
      transient.update { it.copy(isBusy = true, errorMessage = null) }
      when (
        val res =
          repository.createToken(
            TokenCreate(name = cleanName, allowGet = allowGet, ratePerMinute = rateLimit)
          )
      ) {
        is ApiResult.Success ->
          transient.update { it.copy(isBusy = false, newlyCreatedToken = res.data) }
        is ApiResult.HttpError ->
          transient.update { it.copy(isBusy = false, errorMessage = "HTTP ${res.statusCode}: ${res.message}") }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun toggleTokenEnabled(tokenId: String, enabled: Boolean) {
    viewModelScope.launch {
      repository.patchToken(tokenId, TokenPatch(enabled = enabled))
    }
  }

  fun toggleTokenAllowGet(tokenId: String, allowGet: Boolean) {
    viewModelScope.launch {
      repository.patchToken(tokenId, TokenPatch(allowGet = allowGet))
    }
  }

  fun revokeToken(tokenId: String) {
    viewModelScope.launch {
      when (val res = repository.deleteToken(tokenId)) {
        is ApiResult.Success -> transient.update { it.copy(statusMessage = "Token revoked") }
        is ApiResult.HttpError -> transient.update { it.copy(errorMessage = "HTTP ${res.statusCode}: ${res.message}") }
        is ApiResult.NetworkError -> transient.update { it.copy(errorMessage = res.message) }
      }
    }
  }

  fun setOptInPublisherToken(enabled: Boolean, token: String? = null) {
    viewModelScope.launch {
      repository.setOptInPublisherToken(enabled, token)
    }
  }

  fun getStoredPublisherToken(): String? =
    repository.getStoredPublisherToken(uiState.value.settings.backendBaseUrl)

  fun sendTestNotification(publisherToken: String, request: PublishRequest) {
    viewModelScope.launch {
      transient.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
      when (val res = repository.sendTestNotification(publisherToken, request)) {
        is ApiResult.Success ->
          transient.update {
            it.copy(
              isBusy = false,
              statusMessage = "Accepted (HTTP ${res.statusCode}) • ID: ${res.data.id}",
            )
          }
        is ApiResult.HttpError ->
          transient.update {
            it.copy(isBusy = false, errorMessage = "HTTP ${res.statusCode} (${res.code}): ${res.message}")
          }
        is ApiResult.NetworkError ->
          transient.update { it.copy(isBusy = false, errorMessage = res.message) }
      }
    }
  }

  fun updateTimeouts(connectSec: Int, readSec: Int) {
    viewModelScope.launch {
      repository.setTimeouts(connectSec, readSec)
      transient.update { it.copy(statusMessage = "Timeouts updated") }
    }
  }

  fun updateNotificationPrefs(
    defaultChannel: String? = null,
    defaultPriority: Priority? = null,
    soundEnabled: Boolean? = null,
    vibrationEnabled: Boolean? = null,
    quietHoursEnabled: Boolean? = null,
    quietStart: String? = null,
    quietEnd: String? = null,
    showSensitiveOnLockScreen: Boolean? = null,
  ) {
    viewModelScope.launch {
      repository.setNotificationPrefs(
        defaultChannel,
        defaultPriority,
        soundEnabled,
        vibrationEnabled,
        quietHoursEnabled,
        quietStart,
        quietEnd,
        showSensitiveOnLockScreen,
      )
    }
  }

  fun updateStoragePrefs(
    autoDownloadImages: Boolean? = null,
    autoDownloadAttachments: Boolean? = null,
    wifiOnlyDownloads: Boolean? = null,
    historyDays: Int? = null,
    historyMaxItems: Int? = null,
    cacheMib: Int? = null,
  ) {
    viewModelScope.launch {
      repository.setStoragePrefs(
        autoDownloadImages,
        autoDownloadAttachments,
        wifiOnlyDownloads,
        historyDays,
        historyMaxItems,
        cacheMib,
      )
    }
  }

  fun clearMediaCache() {
    viewModelScope.launch {
      val bytes = repository.clearMediaCache()
      transient.update { it.copy(statusMessage = "Cleared ${bytes / 1024} KiB media cache") }
    }
  }

  fun pruneOldHistory() {
    viewModelScope.launch {
      val removed = repository.pruneOldHistory()
      transient.update { it.copy(statusMessage = "Pruned $removed old message(s)") }
    }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { repository.setThemeMode(mode) }
  }

  fun setLanguage(language: AppLanguage) {
    viewModelScope.launch { repository.setLanguage(language) }
  }

  fun setOnboardingSkipped(skipped: Boolean) {
    viewModelScope.launch { repository.setOnboardingSkipped(skipped) }
  }

  fun toggleGuideStep(stepId: String, done: Boolean) {
    viewModelScope.launch { repository.toggleGuideStep(stepId, done) }
  }

  suspend fun buildRedactedDiagnostics(): String = repository.buildRedactedDiagnostics()

  class Factory(private val repository: PushBridgeRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      MainViewModel(repository) as T
  }
}
