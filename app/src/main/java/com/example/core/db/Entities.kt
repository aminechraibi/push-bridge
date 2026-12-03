package com.example.core.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "messages",
  indices = [
    Index(value = ["backendOrigin", "deviceId", "receivedAtEpochMs"]),
    Index(value = ["backendOrigin", "deviceId", "source"]),
    Index(value = ["backendOrigin", "deviceId", "isRead"]),
    Index(value = ["backendOrigin", "deviceId", "channel"]),
  ],
)
data class MessageEntity(
  @PrimaryKey val id: String,
  val backendOrigin: String,
  val deviceId: String,
  val title: String,
  val subtitle: String? = null,
  val message: String? = null,
  val channel: String = "general",
  val priority: String = "normal",
  val source: String? = null,
  val category: String? = null,
  val tag: String? = null,
  val groupKey: String? = null,
  val url: String? = null,
  val imageUrl: String? = null,
  val iconUrl: String? = null,
  val visibility: String = "private",
  val silent: Boolean = false,
  val persistent: Boolean = false,
  val progress: Int? = null,
  val progressMax: Int? = null,
  val indeterminate: Boolean = false,
  val deliveryState: String = "accepted",
  val receivedAtIso: String,
  val receivedAtEpochMs: Long,
  val receivedEventAtIso: String? = null,
  val openedEventAtIso: String? = null,
  val acknowledgedEventAtIso: String? = null,
  val rawPayloadJson: String,
  val rawFilesJson: String = "[]",
  val fullFetched: Boolean = false,
  val isRead: Boolean = false,
  val isArchived: Boolean = false,
  val isFavorite: Boolean = false,
)

@Entity(
  tableName = "event_outbox",
  indices = [Index(value = ["backendOrigin", "deviceId", "messageId"])],
)
data class EventOutboxEntity(
  @PrimaryKey val eventId: String,
  val backendOrigin: String,
  val deviceId: String,
  val messageId: String,
  val eventType: String,
  val atIso: String,
  val attemptCount: Int = 0,
  val lastError: String? = null,
  val createdAtEpochMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "token_summaries",
  indices = [Index(value = ["backendOrigin", "deviceId"])],
)
data class TokenSummaryEntity(
  @PrimaryKey val id: String,
  val backendOrigin: String,
  val deviceId: String,
  val name: String,
  val maskedToken: String,
  val enabled: Boolean,
  val allowGet: Boolean,
  val expiresAt: String?,
  val ratePerMinute: Int?,
)

@Entity(tableName = "sync_cursors")
data class SyncCursorEntity(
  @PrimaryKey val scopeKey: String,
  val backendOrigin: String,
  val deviceId: String,
  val cursor: String?,
  val updatedAtIso: String,
)

@Entity(tableName = "channel_configs")
data class ChannelConfigEntity(
  @PrimaryKey val channelSlug: String,
  val displayName: String,
  val defaultPriority: String = "normal",
  val muted: Boolean = false,
)
