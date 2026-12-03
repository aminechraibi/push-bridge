package com.example.push

import com.example.PushBridgeApp
import com.example.core.model.ApiConstants
import com.example.core.model.FcmPreview
import com.example.core.model.Priority
import com.example.core.model.PushBridgeJson
import com.example.core.model.Visibility
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PushBridgeMessagingService : FirebaseMessagingService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    val app = applicationContext as? PushBridgeApp ?: return
    serviceScope.launch {
      app.container.repository.handleNewFcmToken(token)
      if (app.container.repository.settingsFlow.first().isPaired) {
        SyncScheduler.enqueueFcmTokenSync(applicationContext)
      }
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    super.onMessageReceived(message)
    val data = message.data
    val version = data["v"]
    val id = data["id"]
    val title = data["title"]
    if (version != ApiConstants.API_VERSION || id.isNullOrBlank() || title.isNullOrBlank()) {
      return
    }

    val subtitle = data["subtitle"]
    val channel = data["channel"] ?: "general"
    val priorityRaw = data["priority"] ?: "normal"
    val tag = data["tag"]
    val preview =
      data["preview"]?.let { raw ->
        runCatching { PushBridgeJson.instance.decodeFromString<FcmPreview>(raw) }.getOrNull()
      } ?: FcmPreview(silent = false, visibility = "private")

    val app = applicationContext as? PushBridgeApp ?: return
    serviceScope.launch {
      val repo = app.container.repository
      val settings = repo.settingsFlow.first()
      if (!settings.isPaired) return@launch

      repo.upsertFcmPreviewMessage(
        id = id,
        title = title,
        subtitle = subtitle,
        channel = channel,
        priority = priorityRaw,
        tag = tag,
        preview = preview,
      )

      NotificationRenderer.postNotification(
        context = applicationContext,
        settings = settings,
        messageId = id,
        title = title,
        subtitle = subtitle,
        body = null,
        source = preview.source,
        priority = Priority.fromWire(priorityRaw),
        visibility = Visibility.fromWire(preview.visibility),
        silent = preview.silent ?: false,
        persistent = false,
        tag = tag,
        groupKey = preview.group,
        progress = preview.progress,
        progressMax = preview.progressMax,
        indeterminate = preview.indeterminate ?: false,
        timeoutSeconds = preview.timeout,
        url = null,
        onlyAlertOnce = false,
      )

      SyncScheduler.enqueueFetchMessage(applicationContext, id)
    }
  }

  override fun onDeletedMessages() {
    super.onDeletedMessages()
    SyncScheduler.enqueueInboxSync(applicationContext)
  }

  override fun onDestroy() {
    super.onDestroy()
    serviceScope.cancel()
  }
}
