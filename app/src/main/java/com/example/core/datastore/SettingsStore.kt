package com.example.core.datastore

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.Priority
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by
  preferencesDataStore(name = "pushbridge_settings")

enum class ThemeMode(val wireValue: String) {
  SYSTEM("system"),
  LIGHT("light"),
  DARK("dark");

  companion object {
    fun fromWire(value: String?): ThemeMode =
      entries.firstOrNull { it.wireValue == value } ?: SYSTEM
  }
}

enum class AppLanguage(val tag: String) {
  SYSTEM("system"),
  EN("en"),
  FR("fr"),
  AR("ar");

  companion object {
    fun fromTag(tag: String?): AppLanguage =
      entries.firstOrNull { it.tag == tag } ?: SYSTEM
  }
}

data class PushBridgeSettings(
  val backendBaseUrl: String = "",
  val installationId: String = "",
  val deviceId: String = "",
  val deviceName: String = defaultDeviceName(),
  val fcmToken: String = "",
  val pendingFcmSync: Boolean = false,
  val defaultChannel: String = "general",
  val defaultPriority: Priority = Priority.NORMAL,
  val connectTimeoutSeconds: Int = 10,
  val readTimeoutSeconds: Int = 20,
  val autoDownloadImages: Boolean = true,
  val autoDownloadAttachments: Boolean = false,
  val wifiOnlyDownloads: Boolean = false,
  val historyDays: Int = 30,
  val historyMaxItems: Int = 5000,
  val cacheMib: Int = 25,
  val soundEnabled: Boolean = true,
  val vibrationEnabled: Boolean = true,
  val quietHoursEnabled: Boolean = false,
  val quietStart: String = "22:00",
  val quietEnd: String = "07:00",
  val quietTimezone: String = java.util.TimeZone.getDefault().id,
  val showSensitiveOnLockScreen: Boolean = false,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val language: AppLanguage = AppLanguage.SYSTEM,
  val storePublisherTokenOptIn: Boolean = false,
  val lastHealthOk: Boolean = false,
  val lastHealthCheckedAt: String = "",
  val lastSyncAt: String = "",
  val lastError: String = "",
  val onboardingSkipped: Boolean = false,
  val completedGuideSteps: Set<String> = emptySet(),
) {
  val isPaired: Boolean
    get() = backendBaseUrl.isNotBlank() && deviceId.isNotBlank()

  companion object {
    fun defaultDeviceName(): String {
      val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
      val model = Build.MODEL?.trim().orEmpty()
      val raw =
        if (model.startsWith(manufacturer, ignoreCase = true)) model
        else "$manufacturer $model".trim()
      return raw.ifBlank { "Android Device" }
    }
  }
}

class SettingsStore(private val context: Context) {
  private object Keys {
    val BACKEND_BASE_URL = stringPreferencesKey("backend_base_url")
    val INSTALLATION_ID = stringPreferencesKey("installation_id")
    val DEVICE_ID = stringPreferencesKey("device_id")
    val DEVICE_NAME = stringPreferencesKey("device_name")
    val FCM_TOKEN = stringPreferencesKey("fcm_token")
    val PENDING_FCM_SYNC = booleanPreferencesKey("pending_fcm_sync")
    val DEFAULT_CHANNEL = stringPreferencesKey("default_channel")
    val DEFAULT_PRIORITY = stringPreferencesKey("default_priority")
    val CONNECT_TIMEOUT = intPreferencesKey("connect_timeout_seconds")
    val READ_TIMEOUT = intPreferencesKey("read_timeout_seconds")
    val AUTO_IMAGES = booleanPreferencesKey("auto_download_images")
    val AUTO_ATTACHMENTS = booleanPreferencesKey("auto_download_attachments")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
    val HISTORY_DAYS = intPreferencesKey("history_days")
    val HISTORY_MAX = intPreferencesKey("history_max_items")
    val CACHE_MIB = intPreferencesKey("cache_mib")
    val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
    val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
    val QUIET_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
    val QUIET_START = stringPreferencesKey("quiet_start")
    val QUIET_END = stringPreferencesKey("quiet_end")
    val QUIET_TIMEZONE = stringPreferencesKey("quiet_timezone")
    val SHOW_SENSITIVE_LOCK = booleanPreferencesKey("show_sensitive_on_lock_screen")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val LANGUAGE_CODE = stringPreferencesKey("language_code")
    val STORE_PUB_TOKEN = booleanPreferencesKey("store_publisher_token_opt_in")
    val LAST_HEALTH_OK = booleanPreferencesKey("last_health_ok")
    val LAST_HEALTH_AT = stringPreferencesKey("last_health_checked_at")
    val LAST_SYNC_AT = stringPreferencesKey("last_sync_at")
    val LAST_ERROR = stringPreferencesKey("last_error")
    val ONBOARDING_SKIPPED = booleanPreferencesKey("onboarding_skipped")
    val GUIDE_STEPS = stringSetPreferencesKey("completed_guide_steps")
  }

  val settingsFlow: Flow<PushBridgeSettings> =
    context.dataStore.data.map { prefs ->
      PushBridgeSettings(
        backendBaseUrl = prefs[Keys.BACKEND_BASE_URL] ?: "",
        installationId = prefs[Keys.INSTALLATION_ID] ?: "",
        deviceId = prefs[Keys.DEVICE_ID] ?: "",
        deviceName = prefs[Keys.DEVICE_NAME] ?: PushBridgeSettings.defaultDeviceName(),
        fcmToken = prefs[Keys.FCM_TOKEN] ?: "",
        pendingFcmSync = prefs[Keys.PENDING_FCM_SYNC] ?: false,
        defaultChannel = prefs[Keys.DEFAULT_CHANNEL] ?: "general",
        defaultPriority = Priority.fromWire(prefs[Keys.DEFAULT_PRIORITY]),
        connectTimeoutSeconds = (prefs[Keys.CONNECT_TIMEOUT] ?: 10).coerceIn(1, 60),
        readTimeoutSeconds = (prefs[Keys.READ_TIMEOUT] ?: 20).coerceIn(1, 120),
        autoDownloadImages = prefs[Keys.AUTO_IMAGES] ?: true,
        autoDownloadAttachments = prefs[Keys.AUTO_ATTACHMENTS] ?: false,
        wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
        historyDays = (prefs[Keys.HISTORY_DAYS] ?: 30).coerceIn(1, 3650),
        historyMaxItems = (prefs[Keys.HISTORY_MAX] ?: 5000).coerceIn(100, 50000),
        cacheMib = (prefs[Keys.CACHE_MIB] ?: 25).coerceIn(5, 500),
        soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
        vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
        quietHoursEnabled = prefs[Keys.QUIET_ENABLED] ?: false,
        quietStart = prefs[Keys.QUIET_START] ?: "22:00",
        quietEnd = prefs[Keys.QUIET_END] ?: "07:00",
        quietTimezone = prefs[Keys.QUIET_TIMEZONE] ?: java.util.TimeZone.getDefault().id,
        showSensitiveOnLockScreen = prefs[Keys.SHOW_SENSITIVE_LOCK] ?: false,
        themeMode = ThemeMode.fromWire(prefs[Keys.THEME_MODE]),
        language = AppLanguage.fromTag(prefs[Keys.LANGUAGE_CODE]),
        storePublisherTokenOptIn = prefs[Keys.STORE_PUB_TOKEN] ?: false,
        lastHealthOk = prefs[Keys.LAST_HEALTH_OK] ?: false,
        lastHealthCheckedAt = prefs[Keys.LAST_HEALTH_AT] ?: "",
        lastSyncAt = prefs[Keys.LAST_SYNC_AT] ?: "",
        lastError = prefs[Keys.LAST_ERROR] ?: "",
        onboardingSkipped = prefs[Keys.ONBOARDING_SKIPPED] ?: false,
        completedGuideSteps = prefs[Keys.GUIDE_STEPS] ?: emptySet(),
      )
    }

  suspend fun getOrCreateInstallationId(): String {
    val current = context.dataStore.data.first()[Keys.INSTALLATION_ID]
    if (!current.isNullOrBlank()) return current
    val generated = UUID.randomUUID().toString()
    context.dataStore.edit { it[Keys.INSTALLATION_ID] = generated }
    return generated
  }

  suspend fun setBackendUrl(normalizedOrigin: String) {
    context.dataStore.edit { prefs ->
      prefs[Keys.BACKEND_BASE_URL] = normalizedOrigin
      prefs[Keys.LAST_HEALTH_OK] = false
      prefs[Keys.LAST_HEALTH_AT] = ""
      prefs[Keys.LAST_ERROR] = ""
    }
  }

  suspend fun resetForHostChange(newOrigin: String) {
    context.dataStore.edit { prefs ->
      prefs[Keys.BACKEND_BASE_URL] = newOrigin
      prefs.remove(Keys.DEVICE_ID)
      prefs[Keys.PENDING_FCM_SYNC] = false
      prefs[Keys.LAST_HEALTH_OK] = false
      prefs[Keys.LAST_HEALTH_AT] = ""
      prefs[Keys.LAST_SYNC_AT] = ""
      prefs[Keys.LAST_ERROR] = ""
      prefs[Keys.ONBOARDING_SKIPPED] = false
    }
  }

  suspend fun setPairingResult(deviceId: String, deviceName: String, nowIso: String) {
    context.dataStore.edit { prefs ->
      prefs[Keys.DEVICE_ID] = deviceId
      prefs[Keys.DEVICE_NAME] = deviceName
      prefs[Keys.PENDING_FCM_SYNC] = false
      prefs[Keys.LAST_SYNC_AT] = nowIso
      prefs[Keys.LAST_ERROR] = ""
      prefs[Keys.ONBOARDING_SKIPPED] = false
    }
  }

  suspend fun clearPairingState() {
    context.dataStore.edit { prefs ->
      prefs.remove(Keys.DEVICE_ID)
      prefs[Keys.PENDING_FCM_SYNC] = false
      prefs[Keys.LAST_SYNC_AT] = ""
    }
  }

  suspend fun setDeviceName(name: String) {
    context.dataStore.edit { it[Keys.DEVICE_NAME] = name }
  }

  suspend fun setFcmToken(token: String, pendingSync: Boolean) {
    context.dataStore.edit { prefs ->
      prefs[Keys.FCM_TOKEN] = token
      prefs[Keys.PENDING_FCM_SYNC] = pendingSync
    }
  }

  suspend fun markFcmSynced(nowIso: String) {
    context.dataStore.edit { prefs ->
      prefs[Keys.PENDING_FCM_SYNC] = false
      prefs[Keys.LAST_SYNC_AT] = nowIso
      prefs[Keys.LAST_ERROR] = ""
    }
  }

  suspend fun setHealthResult(ok: Boolean, atIso: String, errorMessage: String = "") {
    context.dataStore.edit { prefs ->
      prefs[Keys.LAST_HEALTH_OK] = ok
      prefs[Keys.LAST_HEALTH_AT] = atIso
      prefs[Keys.LAST_ERROR] = errorMessage
    }
  }

  suspend fun setLastSync(atIso: String) {
    context.dataStore.edit { prefs ->
      prefs[Keys.LAST_SYNC_AT] = atIso
      prefs[Keys.LAST_ERROR] = ""
    }
  }

  suspend fun setLastError(error: String) {
    context.dataStore.edit { it[Keys.LAST_ERROR] = error }
  }

  suspend fun setTimeouts(connectSeconds: Int, readSeconds: Int) {
    context.dataStore.edit { prefs ->
      prefs[Keys.CONNECT_TIMEOUT] = connectSeconds.coerceIn(1, 60)
      prefs[Keys.READ_TIMEOUT] = readSeconds.coerceIn(1, 120)
    }
  }

  suspend fun setNotificationPrefs(
    defaultChannel: String? = null,
    defaultPriority: Priority? = null,
    soundEnabled: Boolean? = null,
    vibrationEnabled: Boolean? = null,
    quietHoursEnabled: Boolean? = null,
    quietStart: String? = null,
    quietEnd: String? = null,
    showSensitiveOnLockScreen: Boolean? = null,
  ) {
    context.dataStore.edit { prefs ->
      defaultChannel?.let { prefs[Keys.DEFAULT_CHANNEL] = it }
      defaultPriority?.let { prefs[Keys.DEFAULT_PRIORITY] = it.wireValue }
      soundEnabled?.let { prefs[Keys.SOUND_ENABLED] = it }
      vibrationEnabled?.let { prefs[Keys.VIBRATION_ENABLED] = it }
      quietHoursEnabled?.let { prefs[Keys.QUIET_ENABLED] = it }
      quietStart?.let { prefs[Keys.QUIET_START] = it }
      quietEnd?.let { prefs[Keys.QUIET_END] = it }
      showSensitiveOnLockScreen?.let { prefs[Keys.SHOW_SENSITIVE_LOCK] = it }
    }
  }

  suspend fun setStoragePrefs(
    autoDownloadImages: Boolean? = null,
    autoDownloadAttachments: Boolean? = null,
    wifiOnlyDownloads: Boolean? = null,
    historyDays: Int? = null,
    historyMaxItems: Int? = null,
    cacheMib: Int? = null,
  ) {
    context.dataStore.edit { prefs ->
      autoDownloadImages?.let { prefs[Keys.AUTO_IMAGES] = it }
      autoDownloadAttachments?.let { prefs[Keys.AUTO_ATTACHMENTS] = it }
      wifiOnlyDownloads?.let { prefs[Keys.WIFI_ONLY] = it }
      historyDays?.let { prefs[Keys.HISTORY_DAYS] = it.coerceIn(1, 3650) }
      historyMaxItems?.let { prefs[Keys.HISTORY_MAX] = it.coerceIn(100, 50000) }
      cacheMib?.let { prefs[Keys.CACHE_MIB] = it.coerceIn(5, 500) }
    }
  }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.dataStore.edit { it[Keys.THEME_MODE] = mode.wireValue }
  }

  suspend fun setLanguage(language: AppLanguage) {
    context.dataStore.edit { it[Keys.LANGUAGE_CODE] = language.tag }
  }

  suspend fun setStorePublisherTokenOptIn(optIn: Boolean) {
    context.dataStore.edit { it[Keys.STORE_PUB_TOKEN] = optIn }
  }

  suspend fun setOnboardingSkipped(skipped: Boolean) {
    context.dataStore.edit { it[Keys.ONBOARDING_SKIPPED] = skipped }
  }

  suspend fun toggleGuideStep(stepId: String, completed: Boolean) {
    context.dataStore.edit { prefs ->
      val current = prefs[Keys.GUIDE_STEPS]?.toMutableSet() ?: mutableSetOf()
      if (completed) current.add(stepId) else current.remove(stepId)
      prefs[Keys.GUIDE_STEPS] = current
    }
  }
}
