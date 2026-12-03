package com.example.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.datastore.PushBridgeSettings
import com.example.core.model.ActionType
import com.example.core.model.NotificationAction
import com.example.core.model.Priority
import com.example.core.model.UrlValidator
import com.example.core.model.Visibility
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

object NotificationChannels {
  const val CHANNEL_LOW = "pb_low"
  const val CHANNEL_NORMAL = "pb_normal"
  const val CHANNEL_HIGH = "pb_high"
  const val CHANNEL_URGENT = "pb_urgent"
  const val CHANNEL_SILENT = "pb_silent"

  data class ChannelSpec(val id: String, val name: String, val importance: Int, val description: String)

  val allSpecs =
    listOf(
      ChannelSpec(CHANNEL_URGENT, "Urgent Alerts", NotificationManager.IMPORTANCE_HIGH, "Time-critical alerts"),
      ChannelSpec(CHANNEL_HIGH, "High Priority", NotificationManager.IMPORTANCE_HIGH, "Important notifications"),
      ChannelSpec(CHANNEL_NORMAL, "General", NotificationManager.IMPORTANCE_DEFAULT, "Standard PushBridge alerts"),
      ChannelSpec(CHANNEL_LOW, "Low Priority", NotificationManager.IMPORTANCE_LOW, "Quiet background updates"),
      ChannelSpec(CHANNEL_SILENT, "Silent History", NotificationManager.IMPORTANCE_MIN, "Silent / quiet-hours alerts"),
    )

  fun ensureChannelsCreated(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    allSpecs.forEach { spec ->
      val existing = manager.getNotificationChannel(spec.id)
      if (existing == null) {
        val channel =
          NotificationChannel(spec.id, spec.name, spec.importance).apply {
            description = spec.description
            if (spec.id == CHANNEL_SILENT) {
              setSound(null, null)
              enableVibration(false)
            }
          }
        manager.createNotificationChannel(channel)
      }
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
      return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun resolveChannelId(priority: Priority, silent: Boolean, settings: PushBridgeSettings): String {
    if (silent || !settings.soundEnabled || isWithinQuietHours(settings)) {
      return CHANNEL_SILENT
    }
    return when (priority) {
      Priority.LOW -> CHANNEL_LOW
      Priority.NORMAL -> CHANNEL_NORMAL
      Priority.HIGH -> CHANNEL_HIGH
      Priority.URGENT -> CHANNEL_URGENT
    }
  }

  fun isWithinQuietHours(settings: PushBridgeSettings, now: ZonedDateTime = ZonedDateTime.now()): Boolean {
    if (!settings.quietHoursEnabled) return false
    val start = parseLocalTime(settings.quietStart) ?: return false
    val end = parseLocalTime(settings.quietEnd) ?: return false
    val zone = runCatching { ZoneId.of(settings.quietTimezone) }.getOrElse { ZoneId.systemDefault() }
    val localNow = now.withZoneSameInstant(zone).toLocalTime()
    return if (start <= end) {
      localNow >= start && localNow < end
    } else {
      localNow >= start || localNow < end
    }
  }

  private fun parseLocalTime(hhmm: String): LocalTime? =
    runCatching { LocalTime.parse(hhmm.trim()) }.getOrNull()
}

object NotificationRenderer {
  const val EXTRA_MESSAGE_ID = "extra_message_id"

  fun notificationIdFor(messageId: String, tag: String?): Int {
    val key = if (!tag.isNullOrBlank()) "tag:$tag" else "id:$messageId"
    return key.hashCode()
  }

  fun postNotification(
    context: Context,
    settings: PushBridgeSettings,
    messageId: String,
    title: String,
    subtitle: String?,
    body: String?,
    source: String?,
    priority: Priority,
    visibility: Visibility,
    silent: Boolean,
    persistent: Boolean,
    tag: String?,
    groupKey: String?,
    progress: Int?,
    progressMax: Int?,
    indeterminate: Boolean,
    timeoutSeconds: Int?,
    url: String?,
    actions: List<NotificationAction> = emptyList(),
    onlyAlertOnce: Boolean = false,
  ): Boolean {
    if (!NotificationChannels.hasNotificationPermission(context)) return false
    NotificationChannels.ensureChannelsCreated(context)

    val channelId = NotificationChannels.resolveChannelId(priority, silent, settings)
    val notifId = notificationIdFor(messageId, tag)

    val openIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_MESSAGE_ID, messageId)
      }
    val openPending =
      PendingIntent.getActivity(
        context,
        notifId,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val effectiveVisibility =
      when (visibility) {
        Visibility.SECRET -> NotificationCompat.VISIBILITY_SECRET
        Visibility.PRIVATE ->
          if (settings.showSensitiveOnLockScreen) NotificationCompat.VISIBILITY_PUBLIC
          else NotificationCompat.VISIBILITY_PRIVATE
        Visibility.PUBLIC -> NotificationCompat.VISIBILITY_PUBLIC
      }

    val builder =
      NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_notification_small)
        .setContentTitle(title)
        .setContentIntent(openPending)
        .setAutoCancel(!persistent)
        .setOngoing(persistent)
        .setOnlyAlertOnce(onlyAlertOnce)
        .setVisibility(effectiveVisibility)

    val subtextParts = listOfNotNull(source?.takeIf { it.isNotBlank() }, subtitle?.takeIf { it.isNotBlank() })
    val contentText = body?.takeIf { it.isNotBlank() } ?: subtitle?.takeIf { it.isNotBlank() }
    if (!contentText.isNullOrBlank()) {
      builder.setContentText(contentText)
      builder.setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
    }
    if (!source.isNullOrBlank()) {
      builder.setSubText(source)
    } else if (subtextParts.size > 1) {
      builder.setSubText(subtitle)
    }

    if (!groupKey.isNullOrBlank()) {
      builder.setGroup(groupKey)
    }

    if (indeterminate || (progress != null && progressMax != null && progressMax > 0)) {
      builder.setProgress(progressMax ?: 0, progress ?: 0, indeterminate)
    }

    if (timeoutSeconds != null && timeoutSeconds > 0) {
      builder.setTimeoutAfter(timeoutSeconds * 1000L)
    }

    if (silent || channelId == NotificationChannels.CHANNEL_SILENT) {
      builder.setSilent(true)
    } else if (!settings.vibrationEnabled) {
      builder.setVibrate(longArrayOf(0L))
    }

    actions.take(3).forEachIndexed { index, action ->
      val actionType = ActionType.fromWire(action.type)
      val reqCode = (notifId * 31) + index + 1
      when (actionType) {
        ActionType.OPEN_URL -> {
          if (UrlValidator.isSafeExternalHttpsUrl(action.value ?: url)) {
            val targetUrl = action.value ?: url!!
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
            val pi =
              PendingIntent.getActivity(
                context,
                reqCode,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
              )
            builder.addAction(0, action.label, pi)
          }
        }
        ActionType.COPY, ActionType.ACKNOWLEDGE, ActionType.DISMISS -> {
          val broadcast =
            Intent(context, NotificationActionReceiver::class.java).apply {
              putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
              putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
              putExtra(NotificationActionReceiver.EXTRA_NOTIF_TAG, tag)
              putExtra(NotificationActionReceiver.EXTRA_ACTION_TYPE, actionType.wireValue)
              putExtra(NotificationActionReceiver.EXTRA_COPY_VALUE, action.value ?: contentText ?: title)
            }
          val pi =
            PendingIntent.getBroadcast(
              context,
              reqCode,
              broadcast,
              PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
          builder.addAction(0, action.label, pi)
        }
        ActionType.UNKNOWN -> Unit
      }
    }

    return runCatching {
        NotificationManagerCompat.from(context).notify(tag, notifId, builder.build())
        true
      }
      .getOrDefault(false)
  }
}
