package com.example.core.repository

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.WorkManager
import com.example.core.datastore.AppLanguage
import com.example.core.datastore.PushBridgeSettings
import com.example.core.datastore.SettingsStore
import com.example.core.datastore.ThemeMode
import com.example.core.db.ChannelConfigEntity
import com.example.core.db.EventOutboxEntity
import com.example.core.db.MessageEntity
import com.example.core.db.PushBridgeDatabase
import com.example.core.db.SyncCursorEntity
import com.example.core.db.TokenSummaryEntity
import com.example.core.firebase.FirebaseClientHelper
import com.example.core.firebase.FirebaseDiagnostics
import com.example.core.model.ApiConstants
import com.example.core.model.DeliveryState
import com.example.core.model.DevicePatch
import com.example.core.model.FcmPreview
import com.example.core.model.HealthResponse
import com.example.core.model.MessageRecord
import com.example.core.model.PairRequest
import com.example.core.model.Priority
import com.example.core.model.PublishRequest
import com.example.core.model.PushBridgeJson
import com.example.core.model.ReceiptEventType
import com.example.core.model.ReceiptRequest
import com.example.core.model.SendResponse
import com.example.core.model.TokenCreate
import com.example.core.model.TokenCreated
import com.example.core.model.TokenPatch
import com.example.core.model.TokenSummary
import com.example.core.model.UrlValidator
import com.example.core.network.ApiResult
import com.example.core.network.PushBridgeApiClient
import com.example.core.security.CredentialStore
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.encodeToString

class PushBridgeRepository(
  private val context: Context,
  val settingsStore: SettingsStore,
  val credentialStore: CredentialStore,
  private val db: PushBridgeDatabase,
  val apiClient: PushBridgeApiClient,
) {
  val settingsFlow: Flow<PushBridgeSettings> = settingsStore.settingsFlow

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  val messagesFlow: Flow<List<MessageEntity>> =
    settingsFlow.flatMapLatest { s ->
      if (s.backendBaseUrl.isBlank() || s.deviceId.isBlank()) flowOf(emptyList())
      else db.messageDao().observeMessages(s.backendBaseUrl, s.deviceId)
    }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  val unreadCountFlow: Flow<Int> =
    settingsFlow.flatMapLatest { s ->
      if (s.backendBaseUrl.isBlank() || s.deviceId.isBlank()) flowOf(0)
      else db.messageDao().observeUnreadCount(s.backendBaseUrl, s.deviceId)
    }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  val tokensFlow: Flow<List<TokenSummaryEntity>> =
    settingsFlow.flatMapLatest { s ->
      if (s.backendBaseUrl.isBlank() || s.deviceId.isBlank()) flowOf(emptyList())
      else db.tokenDao().observeTokens(s.backendBaseUrl, s.deviceId)
    }

  val channelConfigsFlow: Flow<List<ChannelConfigEntity>> = db.channelConfigDao().observeAll()

  fun getFirebaseDiagnostics(): FirebaseDiagnostics = FirebaseClientHelper.readDiagnostics(context)

  suspend fun refreshFcmToken(): Result<String> {
    val result = FirebaseClientHelper.fetchFcmToken(context)
    result.onSuccess { token ->
      val settings = settingsFlow.first()
      val changed = token != settings.fcmToken
      settingsStore.setFcmToken(token, pendingSync = settings.isPaired && changed)
    }
    return result
  }

  suspend fun handleNewFcmToken(token: String) {
    val settings = settingsFlow.first()
    settingsStore.setFcmToken(token, pendingSync = settings.isPaired)
  }

  suspend fun updateBackendUrl(rawUrl: String): Result<String> {
    val normalized =
      UrlValidator.normalizeHttpsOrigin(rawUrl)
        ?: return Result.failure(
          IllegalArgumentException("Enter a valid HTTPS origin (e.g. https://pushbridge.example.workers.dev)")
        )
    val current = settingsFlow.first()
    if (current.backendBaseUrl.isNotBlank() && current.backendBaseUrl != normalized) {
      // Hostname change rule: cancel outstanding jobs, clear prior credentials, inbox, and cursors
      WorkManager.getInstance(context).cancelAllWork()
      credentialStore.clearAll()
      db.messageDao().clearAll()
      db.outboxDao().clearAll()
      db.tokenDao().clearAll()
      db.syncCursorDao().clearAll()
      settingsStore.resetForHostChange(normalized)
    } else {
      settingsStore.setBackendUrl(normalized)
    }
    return Result.success(normalized)
  }

  suspend fun testHealth(rawUrl: String? = null): ApiResult<HealthResponse> {
    val settings = settingsFlow.first()
    val targetUrl =
      if (!rawUrl.isNullOrBlank()) {
        val normResult = updateBackendUrl(rawUrl)
        if (normResult.isFailure) {
          return ApiResult.NetworkError(normResult.exceptionOrNull()?.message ?: "Invalid HTTPS URL")
        }
        normResult.getOrThrow()
      } else {
        settings.backendBaseUrl
      }
    if (targetUrl.isBlank()) {
      return ApiResult.NetworkError("Worker URL is not configured")
    }
    val res = apiClient.getHealth(targetUrl, settings.connectTimeoutSeconds, settings.readTimeoutSeconds)
    val now = Instant.now().toString()
    when (res) {
      is ApiResult.Success -> settingsStore.setHealthResult(res.data.ok, now)
      is ApiResult.HttpError -> settingsStore.setHealthResult(false, now, "${res.statusCode}: ${res.message}")
      is ApiResult.NetworkError -> settingsStore.setHealthResult(false, now, res.message)
    }
    return res
  }

  suspend fun pairDevice(
    rawUrl: String,
    pairingCode: String,
    deviceName: String,
  ): ApiResult<String> {
    val cleanCode = pairingCode.trim()
    if (cleanCode.isBlank()) return ApiResult.NetworkError("Pairing code is required")
    val cleanName = deviceName.trim().ifBlank { PushBridgeSettings.defaultDeviceName() }

    val urlResult = updateBackendUrl(rawUrl)
    if (urlResult.isFailure) {
      return ApiResult.NetworkError(urlResult.exceptionOrNull()?.message ?: "Invalid HTTPS URL")
    }
    val origin = urlResult.getOrThrow()
    val settings = settingsFlow.first()
    val installationId = settingsStore.getOrCreateInstallationId()

    val fcmToken =
      settings.fcmToken.ifBlank {
        val fetched = refreshFcmToken()
        fetched.getOrElse {
          return ApiResult.NetworkError(
            it.message ?: "FCM token unavailable. Check google-services.json."
          )
        }
      }

    val res =
      apiClient.pair(
        origin = origin,
        payload =
          PairRequest(
            code = cleanCode,
            installationId = installationId,
            fcmToken = fcmToken,
            name = cleanName,
          ),
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )

    return when (res) {
      is ApiResult.Success -> {
        credentialStore.saveManagementToken(origin, res.data.managementToken)
        settingsStore.setPairingResult(res.data.deviceId, cleanName, Instant.now().toString())
        ApiResult.Success(res.data.deviceId, res.statusCode)
      }
      is ApiResult.HttpError -> {
        settingsStore.setLastError("Pair failed (${res.statusCode}): ${res.message}")
        res
      }
      is ApiResult.NetworkError -> {
        settingsStore.setLastError("Pair failed: ${res.message}")
        res
      }
    }
  }

  suspend fun syncDevicePatch(newName: String? = null, syncFcm: Boolean = false): ApiResult<Boolean> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")

    val fcmToSend = if (syncFcm) settings.fcmToken.takeIf { it.isNotBlank() } else null
    val nameToSend = newName?.trim()?.takeIf { it.isNotBlank() }
    if (fcmToSend == null && nameToSend == null) return ApiResult.Success(true, 200)

    val res =
      apiClient.patchDevice(
        origin = origin,
        managementToken = mgmtToken,
        payload = DevicePatch(fcmToken = fcmToSend, name = nameToSend),
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )
    return when (res) {
      is ApiResult.Success -> {
        if (nameToSend != null) settingsStore.setDeviceName(nameToSend)
        if (fcmToSend != null) settingsStore.markFcmSynced(Instant.now().toString())
        else settingsStore.setLastSync(Instant.now().toString())
        ApiResult.Success(true, res.statusCode)
      }
      is ApiResult.HttpError -> {
        settingsStore.setLastError("Device update failed (${res.statusCode}): ${res.message}")
        res
      }
      is ApiResult.NetworkError -> {
        settingsStore.setLastError("Device update failed: ${res.message}")
        res
      }
    }
  }

  suspend fun unpairDevice(forceLocalWipeOnNetworkFailure: Boolean): ApiResult<Boolean> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken = credentialStore.getManagementToken(origin)

    if (origin.isNotBlank() && !mgmtToken.isNullOrBlank()) {
      val res =
        apiClient.deleteDevice(
          origin = origin,
          managementToken = mgmtToken,
          connectSec = settings.connectTimeoutSeconds,
          readSec = settings.readTimeoutSeconds,
        )
      if (res !is ApiResult.Success && !forceLocalWipeOnNetworkFailure) {
        return when (res) {
          is ApiResult.HttpError -> res
          is ApiResult.NetworkError -> res
        }
      }
    }
    wipeLocalPairingData()
    return ApiResult.Success(true, 200)
  }

  suspend fun wipeLocalPairingData() {
    WorkManager.getInstance(context).cancelAllWork()
    credentialStore.clearAll()
    db.messageDao().clearAll()
    db.outboxDao().clearAll()
    db.tokenDao().clearAll()
    db.syncCursorDao().clearAll()
    settingsStore.clearPairingState()
  }

  suspend fun upsertFcmPreviewMessage(
    id: String,
    title: String,
    subtitle: String?,
    channel: String,
    priority: String,
    tag: String?,
    preview: FcmPreview,
  ): Boolean {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val deviceId = settings.deviceId
    if (origin.isBlank() || deviceId.isBlank()) return false

    val existing = db.messageDao().getById(id)
    val nowIso = Instant.now().toString()
    val nowMs = System.currentTimeMillis()
    val payloadJson =
      PushBridgeJson.instance.encodeToString(
        PublishRequest(
          title = title,
          subtitle = subtitle,
          channel = channel,
          priority = priority,
          tag = tag,
          source = preview.source,
          silent = preview.silent,
          visibility = preview.visibility,
          progress = preview.progress,
          progressMax = preview.progressMax,
          indeterminate = preview.indeterminate,
          group = preview.group,
          timeout = preview.timeout,
        )
      )

    val nextState =
      if (existing != null) {
        val currentRank = DeliveryState.fromWire(existing.deliveryState).rank
        if (currentRank > DeliveryState.RECEIVED.rank) existing.deliveryState
        else DeliveryState.RECEIVED.wireValue
      } else {
        DeliveryState.RECEIVED.wireValue
      }

    val entity =
      MessageEntity(
        id = id,
        backendOrigin = origin,
        deviceId = deviceId,
        title = existing?.takeIf { it.fullFetched }?.title ?: title,
        subtitle = existing?.takeIf { it.fullFetched }?.subtitle ?: subtitle,
        message = existing?.message,
        channel = existing?.takeIf { it.fullFetched }?.channel ?: channel,
        priority = existing?.takeIf { it.fullFetched }?.priority ?: priority,
        source = existing?.source ?: preview.source,
        category = existing?.category,
        tag = existing?.tag ?: tag,
        groupKey = existing?.groupKey ?: preview.group,
        url = existing?.url,
        imageUrl = existing?.imageUrl,
        iconUrl = existing?.iconUrl,
        visibility = existing?.visibility ?: (preview.visibility ?: "private"),
        silent = existing?.silent ?: (preview.silent ?: false),
        persistent = existing?.persistent ?: false,
        progress = preview.progress ?: existing?.progress,
        progressMax = preview.progressMax ?: existing?.progressMax,
        indeterminate = preview.indeterminate ?: (existing?.indeterminate ?: false),
        deliveryState = nextState,
        receivedAtIso = existing?.receivedAtIso ?: nowIso,
        receivedAtEpochMs = existing?.receivedAtEpochMs ?: nowMs,
        receivedEventAtIso = existing?.receivedEventAtIso ?: nowIso,
        openedEventAtIso = existing?.openedEventAtIso,
        acknowledgedEventAtIso = existing?.acknowledgedEventAtIso,
        rawPayloadJson = existing?.takeIf { it.fullFetched }?.rawPayloadJson ?: payloadJson,
        rawFilesJson = existing?.rawFilesJson ?: "[]",
        fullFetched = existing?.fullFetched ?: false,
        isRead = existing?.isRead ?: false,
        isArchived = existing?.isArchived ?: false,
        isFavorite = existing?.isFavorite ?: false,
      )
    db.messageDao().upsert(entity)
    queueReceiptEvent(id, ReceiptEventType.RECEIVED)
    return existing == null
  }

  suspend fun fetchAndStoreFullMessage(messageId: String): ApiResult<MessageRecord> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")
    val res =
      apiClient.getMessage(
        origin = origin,
        managementToken = mgmtToken,
        messageId = messageId,
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )
    if (res is ApiResult.Success) {
      upsertServerMessageRecord(origin, settings.deviceId, res.data)
      settingsStore.setLastSync(Instant.now().toString())
    }
    return res
  }

  suspend fun syncInboxPages(): ApiResult<Int> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val deviceId = settings.deviceId
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")

    val scopeKey = "$origin|$deviceId"
    var cursor = db.syncCursorDao().get(scopeKey)?.cursor
    var imported = 0
    var pages = 0
    do {
      val res =
        apiClient.listMessages(
          origin = origin,
          managementToken = mgmtToken,
          limit = 50,
          cursor = cursor,
          connectSec = settings.connectTimeoutSeconds,
          readSec = settings.readTimeoutSeconds,
        )
      when (res) {
        is ApiResult.Success -> {
          res.data.items.forEach { record ->
            upsertServerMessageRecord(origin, deviceId, record)
            imported++
          }
          cursor = res.data.nextCursor
          db.syncCursorDao().upsert(
            SyncCursorEntity(
              scopeKey = scopeKey,
              backendOrigin = origin,
              deviceId = deviceId,
              cursor = cursor,
              updatedAtIso = Instant.now().toString(),
            )
          )
          pages++
        }
        is ApiResult.HttpError -> {
          settingsStore.setLastError("Sync failed (${res.statusCode}): ${res.message}")
          return res
        }
        is ApiResult.NetworkError -> {
          settingsStore.setLastError("Sync failed: ${res.message}")
          return res
        }
      }
    } while (!cursor.isNullOrBlank() && pages < 10)

    settingsStore.setLastSync(Instant.now().toString())
    return ApiResult.Success(imported, 200)
  }

  private suspend fun upsertServerMessageRecord(
    origin: String,
    deviceId: String,
    record: MessageRecord,
  ) {
    val existing = db.messageDao().getById(record.id)
    val p = record.payload
    val serverEpochMs =
      runCatching { Instant.parse(record.receivedAt).toEpochMilli() }.getOrElse {
        existing?.receivedAtEpochMs ?: System.currentTimeMillis()
      }
    val serverState = DeliveryState.fromWire(record.status)
    val localState = existing?.let { DeliveryState.fromWire(it.deliveryState) }
    val effectiveState =
      if (localState != null && localState.rank > serverState.rank) localState.wireValue
      else serverState.wireValue

    db.messageDao().upsert(
      MessageEntity(
        id = record.id,
        backendOrigin = origin,
        deviceId = deviceId.ifBlank { record.deviceId },
        title = p.title,
        subtitle = p.subtitle,
        message = p.message,
        channel = p.channel ?: "general",
        priority = p.priority ?: "normal",
        source = p.source,
        category = p.category,
        tag = p.tag,
        groupKey = p.group,
        url = p.url,
        imageUrl = p.image,
        iconUrl = p.icon,
        visibility = p.visibility ?: "private",
        silent = p.silent ?: false,
        persistent = p.persistent ?: false,
        progress = p.progress,
        progressMax = p.progressMax,
        indeterminate = p.indeterminate ?: false,
        deliveryState = effectiveState,
        receivedAtIso = record.receivedAt.ifBlank { existing?.receivedAtIso ?: Instant.now().toString() },
        receivedAtEpochMs = serverEpochMs,
        receivedEventAtIso = existing?.receivedEventAtIso,
        openedEventAtIso = existing?.openedEventAtIso,
        acknowledgedEventAtIso = existing?.acknowledgedEventAtIso,
        rawPayloadJson = PushBridgeJson.instance.encodeToString(p),
        rawFilesJson = PushBridgeJson.instance.encodeToString(record.files),
        fullFetched = true,
        isRead = existing?.isRead ?: false,
        isArchived = existing?.isArchived ?: false,
        isFavorite = existing?.isFavorite ?: false,
      )
    )
  }

  suspend fun queueReceiptEvent(messageId: String, type: ReceiptEventType) {
    val settings = settingsFlow.first()
    if (!settings.isPaired) return
    val existing = db.messageDao().getById(messageId) ?: return
    val nowIso = Instant.now().toString()
    val targetState =
      when (type) {
        ReceiptEventType.RECEIVED -> DeliveryState.RECEIVED
        ReceiptEventType.OPENED -> DeliveryState.OPENED
        ReceiptEventType.ACKNOWLEDGED -> DeliveryState.ACKNOWLEDGED
      }
    val currentState = DeliveryState.fromWire(existing.deliveryState)
    val nextState = if (targetState.rank > currentState.rank) targetState.wireValue else existing.deliveryState
    db.messageDao().upsert(
      existing.copy(
        deliveryState = nextState,
        isRead = if (type == ReceiptEventType.OPENED || type == ReceiptEventType.ACKNOWLEDGED) true else existing.isRead,
        receivedEventAtIso = if (type == ReceiptEventType.RECEIVED) existing.receivedEventAtIso ?: nowIso else existing.receivedEventAtIso,
        openedEventAtIso = if (type == ReceiptEventType.OPENED) existing.openedEventAtIso ?: nowIso else existing.openedEventAtIso,
        acknowledgedEventAtIso = if (type == ReceiptEventType.ACKNOWLEDGED) existing.acknowledgedEventAtIso ?: nowIso else existing.acknowledgedEventAtIso,
      )
    )
    db.outboxDao().insertIfAbsent(
      EventOutboxEntity(
        eventId = UUID.randomUUID().toString(),
        backendOrigin = settings.backendBaseUrl,
        deviceId = settings.deviceId,
        messageId = messageId,
        eventType = type.wireValue,
        atIso = nowIso,
      )
    )
  }

  suspend fun flushEventOutbox(): Boolean {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken = credentialStore.getManagementToken(origin) ?: return true
    val pending = db.outboxDao().pendingForOrigin(origin)
    var allSucceeded = true
    for (item in pending) {
      val res =
        apiClient.postReceipt(
          origin = origin,
          managementToken = mgmtToken,
          messageId = item.messageId,
          receipt = ReceiptRequest(event = item.eventType, eventId = item.eventId, at = item.atIso),
          connectSec = settings.connectTimeoutSeconds,
          readSec = settings.readTimeoutSeconds,
        )
      when (res) {
        is ApiResult.Success -> db.outboxDao().deleteByEventId(item.eventId)
        is ApiResult.HttpError -> {
          if (res.isTransient) {
            db.outboxDao().recordFailure(item.eventId, "${res.statusCode}: ${res.message}")
            allSucceeded = false
          } else {
            // Non-retryable 4xx (except 429) — drop to avoid endless retry loop
            db.outboxDao().deleteByEventId(item.eventId)
          }
        }
        is ApiResult.NetworkError -> {
          db.outboxDao().recordFailure(item.eventId, res.message)
          allSucceeded = false
        }
      }
    }
    return allSucceeded
  }

  suspend fun refreshTokens(): ApiResult<List<TokenSummary>> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")
    val res =
      apiClient.listTokens(
        origin = origin,
        managementToken = mgmtToken,
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )
    if (res is ApiResult.Success) {
      db.tokenDao().clearForScope(origin, settings.deviceId)
      db.tokenDao().upsertAll(
        res.data.items.map { t ->
          TokenSummaryEntity(
            id = t.id,
            backendOrigin = origin,
            deviceId = settings.deviceId,
            name = t.name,
            maskedToken = t.maskedToken,
            enabled = t.enabled,
            allowGet = t.allowGet,
            expiresAt = t.expiresAt,
            ratePerMinute = t.ratePerMinute,
          )
        }
      )
      return ApiResult.Success(res.data.items, res.statusCode)
    }
    return when (res) {
      is ApiResult.HttpError -> res
      is ApiResult.NetworkError -> res
      is ApiResult.Success -> ApiResult.Success(emptyList(), res.statusCode)
    }
  }

  suspend fun createToken(request: TokenCreate): ApiResult<TokenCreated> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")
    val res =
      apiClient.createToken(
        origin = origin,
        managementToken = mgmtToken,
        payload = request,
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )
    if (res is ApiResult.Success) {
      if (settings.storePublisherTokenOptIn) {
        credentialStore.saveOptInPublisherToken(origin, res.data.token)
      }
      refreshTokens()
    }
    return res
  }

  suspend fun patchToken(tokenId: String, patch: TokenPatch): ApiResult<TokenSummary> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")
    val res =
      apiClient.patchToken(
        origin = origin,
        managementToken = mgmtToken,
        tokenId = tokenId,
        payload = patch,
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )
    if (res is ApiResult.Success) refreshTokens()
    return res
  }

  suspend fun deleteToken(tokenId: String): ApiResult<Boolean> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    val mgmtToken =
      credentialStore.getManagementToken(origin)
        ?: return ApiResult.NetworkError("Device not paired")
    val res =
      apiClient.deleteToken(
        origin = origin,
        managementToken = mgmtToken,
        tokenId = tokenId,
        connectSec = settings.connectTimeoutSeconds,
        readSec = settings.readTimeoutSeconds,
      )
    if (res is ApiResult.Success) {
      db.tokenDao().deleteById(tokenId)
      return ApiResult.Success(true, res.statusCode)
    }
    return when (res) {
      is ApiResult.HttpError -> res
      is ApiResult.NetworkError -> res
      is ApiResult.Success -> ApiResult.Success(true, res.statusCode)
    }
  }

  suspend fun sendTestNotification(
    publisherToken: String,
    payload: PublishRequest,
  ): ApiResult<SendResponse> {
    val settings = settingsFlow.first()
    val origin = settings.backendBaseUrl
    if (origin.isBlank()) return ApiResult.NetworkError("Worker URL is not configured")
    if (publisherToken.isBlank()) return ApiResult.NetworkError("Publisher token is required")
    return apiClient.sendJson(
      origin = origin,
      publisherToken = publisherToken.trim(),
      payload = payload,
      idempotencyKey = payload.id,
      connectSec = settings.connectTimeoutSeconds,
      readSec = settings.readTimeoutSeconds,
    )
  }

  suspend fun markRead(id: String, read: Boolean) = db.messageDao().setRead(id, read)

  suspend fun markArchived(id: String, archived: Boolean) = db.messageDao().setArchived(id, archived)

  suspend fun markFavorite(id: String, favorite: Boolean) = db.messageDao().setFavorite(id, favorite)

  suspend fun deleteMessage(id: String) = db.messageDao().deleteById(id)

  suspend fun pruneOldHistory(): Int {
    val s = settingsFlow.first()
    if (!s.isPaired) return 0
    val cutoff = System.currentTimeMillis() - s.historyDays.toLong() * 86_400_000L
    return db.messageDao().pruneOlderThan(s.backendBaseUrl, s.deviceId, cutoff)
  }

  suspend fun clearMediaCache(): Long {
    val dir = context.cacheDir
    val imageCache = dir.resolve("image_cache")
    val bytes =
      imageCache
        .takeIf { it.exists() }
        ?.walkBottomUp()
        ?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    imageCache.deleteRecursively()
    return bytes
  }

  suspend fun setOptInPublisherToken(enabled: Boolean, tokenToSave: String? = null) {
    val s = settingsFlow.first()
    settingsStore.setStorePublisherTokenOptIn(enabled)
    if (!enabled) {
      credentialStore.clearPublisherToken()
    } else if (!tokenToSave.isNullOrBlank() && s.backendBaseUrl.isNotBlank()) {
      credentialStore.saveOptInPublisherToken(s.backendBaseUrl, tokenToSave.trim())
    }
  }

  fun getStoredPublisherToken(origin: String): String? =
    if (origin.isBlank()) null else credentialStore.getOptInPublisherToken(origin)

  suspend fun buildRedactedDiagnostics(): String {
    val s = settingsFlow.first()
    val fb = getFirebaseDiagnostics()
    val pkgInfo =
      runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    val versionName = pkgInfo?.versionName ?: "unknown"
    val versionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
    val maskedFcm =
      if (s.fcmToken.length > 10) "${s.fcmToken.take(6)}…${s.fcmToken.takeLast(4)}"
      else if (s.fcmToken.isNotBlank()) "present (masked)"
      else "none"

    return buildString {
      appendLine("PushBridge Diagnostics (Secrets Redacted)")
      appendLine("App Version: $versionName ($versionCode)")
      appendLine("Android SDK: ${Build.VERSION.SDK_INT} (${Build.MODEL})")
      appendLine("API Contract: v${ApiConstants.API_VERSION}")
      appendLine("Worker Origin: ${s.backendBaseUrl.ifBlank { "(not set)" }}")
      appendLine("Paired: ${s.isPaired}")
      appendLine("Device ID: ${s.deviceId.ifBlank { "(none)" }}")
      appendLine("Management Token Present: ${credentialStore.hasManagementToken(s.backendBaseUrl)}")
      appendLine("FCM Token: $maskedFcm (pendingSync=${s.pendingFcmSync})")
      appendLine("Firebase Config Present: ${fb.isConfigured}")
      appendLine("Firebase Project ID: ${fb.projectId.ifBlank { "(missing google-services.json)" }}")
      appendLine("Last Health OK: ${s.lastHealthOk} at ${s.lastHealthCheckedAt.ifBlank { "never" }}")
      appendLine("Last Sync: ${s.lastSyncAt.ifBlank { "never" }}")
      appendLine("Last Error: ${s.lastError.ifBlank { "none" }}")
    }
  }

  suspend fun setThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)

  suspend fun setLanguage(language: AppLanguage) = settingsStore.setLanguage(language)

  suspend fun setOnboardingSkipped(skipped: Boolean) = settingsStore.setOnboardingSkipped(skipped)

  suspend fun toggleGuideStep(stepId: String, done: Boolean) =
    settingsStore.toggleGuideStep(stepId, done)

  suspend fun setNotificationPrefs(
    defaultChannel: String? = null,
    defaultPriority: Priority? = null,
    soundEnabled: Boolean? = null,
    vibrationEnabled: Boolean? = null,
    quietHoursEnabled: Boolean? = null,
    quietStart: String? = null,
    quietEnd: String? = null,
    showSensitiveOnLockScreen: Boolean? = null,
  ) =
    settingsStore.setNotificationPrefs(
      defaultChannel,
      defaultPriority,
      soundEnabled,
      vibrationEnabled,
      quietHoursEnabled,
      quietStart,
      quietEnd,
      showSensitiveOnLockScreen,
    )

  suspend fun setStoragePrefs(
    autoDownloadImages: Boolean? = null,
    autoDownloadAttachments: Boolean? = null,
    wifiOnlyDownloads: Boolean? = null,
    historyDays: Int? = null,
    historyMaxItems: Int? = null,
    cacheMib: Int? = null,
  ) =
    settingsStore.setStoragePrefs(
      autoDownloadImages,
      autoDownloadAttachments,
      wifiOnlyDownloads,
      historyDays,
      historyMaxItems,
      cacheMib,
    )

  suspend fun setTimeouts(connectSec: Int, readSec: Int) =
    settingsStore.setTimeouts(connectSec, readSec)
}
