package com.example.core.model

import java.net.URI
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

object PushBridgeJson {
  val instance = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    explicitNulls = false
  }
}

object ApiConstants {
  const val API_VERSION = "1"
  const val MAX_TITLE_CHARS = 150
  const val MAX_SUBTITLE_CHARS = 500
  const val MAX_MESSAGE_CHARS = 4000
  const val MAX_JSON_PAYLOAD_BYTES = 16 * 1024
  const val MAX_GET_QUERY_BYTES = 2 * 1024
  const val MAX_IMAGE_BYTES = 1024 * 1024
  const val MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024
  const val MAX_FCM_PREVIEW_TARGET_BYTES = 3000
  const val MAX_TTL_SECONDS = 2_419_200
  const val DEFAULT_TTL_SECONDS = 86_400

  const val ENDPOINT_HEALTH = "/health"
  const val ENDPOINT_PAIR = "/v1/pair"
  const val ENDPOINT_DEVICE_ME = "/v1/devices/me"
  const val ENDPOINT_TOKENS = "/v1/tokens"
  const val ENDPOINT_SEND = "/v1/send"
  const val ENDPOINT_MESSAGES = "/v1/messages"
  const val ENDPOINT_FILES = "/v1/files"
}

enum class Priority(val wireValue: String) {
  LOW("low"),
  NORMAL("normal"),
  HIGH("high"),
  URGENT("urgent");

  companion object {
    fun fromWire(value: String?): Priority =
      entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: NORMAL
  }
}

enum class Visibility(val wireValue: String) {
  PUBLIC("public"),
  PRIVATE("private"),
  SECRET("secret");

  companion object {
    fun fromWire(value: String?): Visibility =
      entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: PRIVATE
  }
}

enum class ActionType(val wireValue: String) {
  OPEN_URL("open_url"),
  COPY("copy"),
  ACKNOWLEDGE("acknowledge"),
  DISMISS("dismiss"),
  UNKNOWN("unknown");

  companion object {
    fun fromWire(value: String?): ActionType =
      entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: UNKNOWN
  }
}

enum class DeliveryState(val wireValue: String, val rank: Int) {
  ACCEPTED("accepted", 0),
  FCM_ACCEPTED("fcm_accepted", 1),
  FCM_FAILED("fcm_failed", 1),
  RECEIVED("received", 2),
  OPENED("opened", 3),
  ACKNOWLEDGED("acknowledged", 4);

  companion object {
    fun fromWire(value: String?): DeliveryState =
      entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: ACCEPTED
  }
}

enum class ReceiptEventType(val wireValue: String) {
  RECEIVED("received"),
  OPENED("opened"),
  ACKNOWLEDGED("acknowledged"),
}

@Serializable
data class HealthResponse(
  @SerialName("ok") val ok: Boolean = false,
  @SerialName("version") val version: String = "",
)

@Serializable
data class OkResponse(
  @SerialName("ok") val ok: Boolean = false,
)

@Serializable
data class PairRequest(
  @SerialName("code") val code: String,
  @SerialName("installation_id") val installationId: String,
  @SerialName("fcm_token") val fcmToken: String,
  @SerialName("name") val name: String,
)

@Serializable
data class PairResponse(
  @SerialName("device_id") val deviceId: String,
  @SerialName("management_token") val managementToken: String,
)

@Serializable
data class DevicePatch(
  @SerialName("fcm_token") val fcmToken: String? = null,
  @SerialName("name") val name: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TokenCreate(
  @SerialName("name") val name: String,
  @EncodeDefault @SerialName("allow_get") val allowGet: Boolean = false,
  @SerialName("expires_at") val expiresAt: String? = null,
  @SerialName("rate_per_minute") val ratePerMinute: Int? = null,
)

@Serializable
data class TokenPatch(
  @SerialName("name") val name: String? = null,
  @SerialName("enabled") val enabled: Boolean? = null,
  @SerialName("expires_at") val expiresAt: String? = null,
  @SerialName("allow_get") val allowGet: Boolean? = null,
  @SerialName("rate_per_minute") val ratePerMinute: Int? = null,
)

@Serializable
data class TokenSummary(
  @SerialName("id") val id: String,
  @SerialName("name") val name: String,
  @SerialName("masked_token") val maskedToken: String = "",
  @SerialName("enabled") val enabled: Boolean = true,
  @SerialName("allow_get") val allowGet: Boolean = false,
  @SerialName("expires_at") val expiresAt: String? = null,
  @SerialName("rate_per_minute") val ratePerMinute: Int? = null,
)

@Serializable
data class TokenCreated(
  @SerialName("id") val id: String,
  @SerialName("name") val name: String,
  @SerialName("token") val token: String,
  @SerialName("masked_token") val maskedToken: String = "",
  @SerialName("enabled") val enabled: Boolean = true,
  @SerialName("allow_get") val allowGet: Boolean = false,
  @SerialName("expires_at") val expiresAt: String? = null,
  @SerialName("rate_per_minute") val ratePerMinute: Int? = null,
)

@Serializable
data class TokenList(
  @SerialName("items") val items: List<TokenSummary> = emptyList(),
)

@Serializable
data class NotificationAction(
  @SerialName("id") val id: String,
  @SerialName("label") val label: String,
  @SerialName("type") val type: String,
  @SerialName("value") val value: String? = null,
)

@Serializable
data class PublishRequest(
  @SerialName("title") val title: String,
  @SerialName("subtitle") val subtitle: String? = null,
  @SerialName("message") val message: String? = null,
  @SerialName("image") val image: String? = null,
  @SerialName("icon") val icon: String? = null,
  @SerialName("url") val url: String? = null,
  @SerialName("priority") val priority: String? = null,
  @SerialName("channel") val channel: String? = null,
  @SerialName("category") val category: String? = null,
  @SerialName("source") val source: String? = null,
  @SerialName("sound") val sound: String? = null,
  @SerialName("vibration") val vibration: Boolean? = null,
  @SerialName("color") val color: String? = null,
  @SerialName("silent") val silent: Boolean? = null,
  @SerialName("persistent") val persistent: Boolean? = null,
  @SerialName("timestamp") val timestamp: String? = null,
  @SerialName("ttl") val ttl: Int? = null,
  @SerialName("tag") val tag: String? = null,
  @SerialName("group") val group: String? = null,
  @SerialName("progress") val progress: Int? = null,
  @SerialName("progress_max") val progressMax: Int? = null,
  @SerialName("indeterminate") val indeterminate: Boolean? = null,
  @SerialName("timeout") val timeout: Int? = null,
  @SerialName("visibility") val visibility: String? = null,
  @SerialName("attachment") val attachment: String? = null,
  @SerialName("actions") val actions: List<NotificationAction>? = null,
  @SerialName("device") val device: String? = null,
  @SerialName("metadata") val metadata: JsonObject? = null,
  @SerialName("id") val id: String? = null,
)

@Serializable
data class SendResponse(
  @SerialName("id") val id: String,
  @SerialName("status") val status: String,
)

@Serializable
data class FcmPreview(
  @SerialName("silent") val silent: Boolean? = null,
  @SerialName("visibility") val visibility: String? = null,
  @SerialName("progress") val progress: Int? = null,
  @SerialName("progress_max") val progressMax: Int? = null,
  @SerialName("indeterminate") val indeterminate: Boolean? = null,
  @SerialName("group") val group: String? = null,
  @SerialName("timeout") val timeout: Int? = null,
  @SerialName("source") val source: String? = null,
)

@Serializable
data class FileDescriptor(
  @SerialName("id") val id: String,
  @SerialName("kind") val kind: String = "attachment",
  @SerialName("name") val name: String? = null,
  @SerialName("mime") val mime: String? = null,
  @SerialName("bytes") val bytes: Long = 0L,
  @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class MessageRecord(
  @SerialName("id") val id: String,
  @SerialName("device_id") val deviceId: String = "",
  @SerialName("received_at") val receivedAt: String = "",
  @SerialName("status") val status: String = "accepted",
  @SerialName("payload") val payload: PublishRequest,
  @SerialName("files") val files: List<FileDescriptor> = emptyList(),
)

@Serializable
data class MessagePage(
  @SerialName("items") val items: List<MessageRecord> = emptyList(),
  @SerialName("next_cursor") val nextCursor: String? = null,
)

@Serializable
data class ReceiptRequest(
  @SerialName("event") val event: String,
  @SerialName("event_id") val eventId: String,
  @SerialName("at") val at: String,
)

@Serializable
data class ApiErrorBody(
  @SerialName("code") val code: String = "UNKNOWN",
  @SerialName("message") val message: String = "Unknown error",
)

@Serializable
data class ApiError(
  @SerialName("error") val error: ApiErrorBody = ApiErrorBody(),
  @SerialName("request_id") val requestId: String? = null,
)

object UrlValidator {
  /**
   * Normalizes and validates an HTTPS origin (no path beyond optional /, no query, no fragment,
   * no embedded userinfo). Returns null if invalid.
   */
  fun normalizeHttpsOrigin(raw: String): String? {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isEmpty()) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    val host = uri.host ?: return null
    if (host.isBlank()) return null
    if (uri.userInfo != null) return null
    if (uri.rawQuery != null || uri.rawFragment != null) return null
    if (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") return null
    val portSuffix = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
    return "https://${host.lowercase()}$portSuffix"
  }

  fun isSafeExternalHttpsUrl(raw: String?): Boolean {
    if (raw.isNullOrBlank()) return false
    val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
  }

  fun isSameOrigin(originA: String, urlB: String): Boolean {
    val a = runCatching { URI(originA) }.getOrNull() ?: return false
    val b = runCatching { URI(urlB) }.getOrNull() ?: return false
    val portA = if (a.port == -1) 443 else a.port
    val portB = if (b.port == -1) 443 else b.port
    return a.scheme.equals(b.scheme, ignoreCase = true) &&
      a.host.equals(b.host, ignoreCase = true) &&
      portA == portB
  }
}
