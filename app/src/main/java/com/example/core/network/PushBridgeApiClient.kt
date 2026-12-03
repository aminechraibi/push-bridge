package com.example.core.network

import com.example.core.model.ApiConstants
import com.example.core.model.ApiError
import com.example.core.model.DevicePatch
import com.example.core.model.HealthResponse
import com.example.core.model.MessagePage
import com.example.core.model.MessageRecord
import com.example.core.model.OkResponse
import com.example.core.model.PairRequest
import com.example.core.model.PairResponse
import com.example.core.model.PublishRequest
import com.example.core.model.PushBridgeJson
import com.example.core.model.ReceiptRequest
import com.example.core.model.SendResponse
import com.example.core.model.TokenCreate
import com.example.core.model.TokenCreated
import com.example.core.model.TokenList
import com.example.core.model.TokenPatch
import com.example.core.model.TokenSummary
import com.example.core.model.UrlValidator
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface ApiResult<out T> {
  data class Success<T>(val data: T, val statusCode: Int) : ApiResult<T>

  data class HttpError(
    val statusCode: Int,
    val code: String,
    val message: String,
    val requestId: String? = null,
    val retryAfterSeconds: Long? = null,
  ) : ApiResult<Nothing> {
    val isTransient: Boolean
      get() = statusCode == 429 || statusCode in 500..599
  }

  data class NetworkError(val message: String) : ApiResult<Nothing>
}

class PushBridgeApiClient(
  private val baseClient: OkHttpClient =
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .build(),
) {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val json = PushBridgeJson.instance

  private fun clientForTimeouts(connectSec: Int, readSec: Int): OkHttpClient =
    baseClient
      .newBuilder()
      .connectTimeout(connectSec.coerceIn(1, 60).toLong(), TimeUnit.SECONDS)
      .readTimeout(readSec.coerceIn(1, 120).toLong(), TimeUnit.SECONDS)
      .writeTimeout(readSec.coerceIn(1, 120).toLong(), TimeUnit.SECONDS)
      .build()

  suspend fun getHealth(
    origin: String,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<HealthResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val request = Request.Builder().url("$cleanOrigin${ApiConstants.ENDPOINT_HEALTH}").get().build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { body ->
      json.decodeFromString<HealthResponse>(body)
    }
  }

  suspend fun pair(
    origin: String,
    payload: PairRequest,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<PairResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val body = json.encodeToString(payload).toRequestBody(jsonMediaType)
    val request = Request.Builder().url("$cleanOrigin${ApiConstants.ENDPOINT_PAIR}").post(body).build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<PairResponse>(raw)
    }
  }

  suspend fun patchDevice(
    origin: String,
    managementToken: String,
    payload: DevicePatch,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<OkResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val body = json.encodeToString(payload).toRequestBody(jsonMediaType)
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_DEVICE_ME}")
        .header("Authorization", "Bearer $managementToken")
        .patch(body)
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<OkResponse>(raw)
    }
  }

  suspend fun deleteDevice(
    origin: String,
    managementToken: String,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<OkResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_DEVICE_ME}")
        .header("Authorization", "Bearer $managementToken")
        .delete()
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      if (raw.isBlank()) OkResponse(ok = true) else json.decodeFromString<OkResponse>(raw)
    }
  }

  suspend fun listTokens(
    origin: String,
    managementToken: String,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<TokenList> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_TOKENS}")
        .header("Authorization", "Bearer $managementToken")
        .get()
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<TokenList>(raw)
    }
  }

  suspend fun createToken(
    origin: String,
    managementToken: String,
    payload: TokenCreate,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<TokenCreated> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val body = json.encodeToString(payload).toRequestBody(jsonMediaType)
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_TOKENS}")
        .header("Authorization", "Bearer $managementToken")
        .post(body)
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<TokenCreated>(raw)
    }
  }

  suspend fun patchToken(
    origin: String,
    managementToken: String,
    tokenId: String,
    payload: TokenPatch,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<TokenSummary> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val body = json.encodeToString(payload).toRequestBody(jsonMediaType)
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_TOKENS}/$tokenId")
        .header("Authorization", "Bearer $managementToken")
        .patch(body)
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<TokenSummary>(raw)
    }
  }

  suspend fun deleteToken(
    origin: String,
    managementToken: String,
    tokenId: String,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<OkResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_TOKENS}/$tokenId")
        .header("Authorization", "Bearer $managementToken")
        .delete()
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      if (raw.isBlank()) OkResponse(ok = true) else json.decodeFromString<OkResponse>(raw)
    }
  }

  suspend fun listMessages(
    origin: String,
    managementToken: String,
    limit: Int = 50,
    cursor: String? = null,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<MessagePage> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val httpUrl =
      "$cleanOrigin${ApiConstants.ENDPOINT_MESSAGES}"
        .toHttpUrlOrNull()
        ?.newBuilder()
        ?.addQueryParameter("limit", limit.toString())
        ?.apply { if (!cursor.isNullOrBlank()) addQueryParameter("cursor", cursor) }
        ?.build()
        ?: return ApiResult.NetworkError("Invalid messages URL")
    val request =
      Request.Builder()
        .url(httpUrl)
        .header("Authorization", "Bearer $managementToken")
        .get()
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<MessagePage>(raw)
    }
  }

  suspend fun getMessage(
    origin: String,
    managementToken: String,
    messageId: String,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<MessageRecord> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_MESSAGES}/$messageId")
        .header("Authorization", "Bearer $managementToken")
        .get()
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<MessageRecord>(raw)
    }
  }

  suspend fun postReceipt(
    origin: String,
    managementToken: String,
    messageId: String,
    receipt: ReceiptRequest,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<OkResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val body = json.encodeToString(receipt).toRequestBody(jsonMediaType)
    val request =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_MESSAGES}/$messageId/events")
        .header("Authorization", "Bearer $managementToken")
        .post(body)
        .build()
    return executeJson(request, cleanOrigin, connectSec, readSec) { raw ->
      if (raw.isBlank()) OkResponse(ok = true) else json.decodeFromString<OkResponse>(raw)
    }
  }

  suspend fun sendJson(
    origin: String,
    publisherToken: String,
    payload: PublishRequest,
    idempotencyKey: String? = null,
    connectSec: Int = 10,
    readSec: Int = 20,
  ): ApiResult<SendResponse> {
    val cleanOrigin =
      UrlValidator.normalizeHttpsOrigin(origin)
        ?: return ApiResult.NetworkError("Invalid HTTPS Worker origin")
    val encoded = json.encodeToString(payload)
    if (encoded.toByteArray(Charsets.UTF_8).size > ApiConstants.MAX_JSON_PAYLOAD_BYTES) {
      return ApiResult.HttpError(413, "PAYLOAD_TOO_LARGE", "JSON payload exceeds 16 KiB limit")
    }
    val builder =
      Request.Builder()
        .url("$cleanOrigin${ApiConstants.ENDPOINT_SEND}")
        .header("Authorization", "Bearer $publisherToken")
        .post(encoded.toRequestBody(jsonMediaType))
    if (!idempotencyKey.isNullOrBlank()) {
      builder.header("Idempotency-Key", idempotencyKey)
    }
    return executeJson(builder.build(), cleanOrigin, connectSec, readSec) { raw ->
      json.decodeFromString<SendResponse>(raw)
    }
  }

  private suspend fun <T> executeJson(
    request: Request,
    expectedOrigin: String,
    connectSec: Int,
    readSec: Int,
    decoder: (String) -> T,
  ): ApiResult<T> =
    withContext(Dispatchers.IO) {
      try {
        if (!UrlValidator.isSameOrigin(expectedOrigin, request.url.toString())) {
          return@withContext ApiResult.NetworkError("Blocked cross-origin request")
        }
        val response = clientForTimeouts(connectSec, readSec).newCall(request).execute()
        response.use { res ->
          if (res.isRedirect) {
            val location = res.header("Location")
            return@withContext ApiResult.NetworkError(
              if (location != null && !UrlValidator.isSameOrigin(expectedOrigin, location)) {
                "Rejected cross-origin redirect"
              } else {
                "Unexpected HTTP redirect (${res.code})"
              }
            )
          }
          val raw = res.body?.string().orEmpty()
          if (res.isSuccessful) {
            val parsed = decoder(raw)
            ApiResult.Success(parsed, res.code)
          } else {
            val retryAfter = res.header("Retry-After")?.toLongOrNull()
            val err = runCatching { json.decodeFromString<ApiError>(raw) }.getOrNull()
            ApiResult.HttpError(
              statusCode = res.code,
              code = err?.error?.code ?: "HTTP_${res.code}",
              message = err?.error?.message ?: res.message.ifBlank { "HTTP ${res.code}" },
              requestId = err?.requestId,
              retryAfterSeconds = retryAfter,
            )
          }
        }
      } catch (e: IOException) {
        ApiResult.NetworkError(e.message ?: "Network error")
      } catch (e: Exception) {
        ApiResult.NetworkError(e.message ?: "Unexpected response")
      }
    }
}
