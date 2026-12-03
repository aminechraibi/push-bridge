package com.example

import com.example.core.model.ApiError
import com.example.core.model.DeliveryState
import com.example.core.model.FcmPreview
import com.example.core.model.HealthResponse
import com.example.core.model.MessagePage
import com.example.core.model.PairRequest
import com.example.core.model.PairResponse
import com.example.core.model.Priority
import com.example.core.model.PublishRequest
import com.example.core.model.PushBridgeJson
import com.example.core.model.ReceiptRequest
import com.example.core.model.SendResponse
import com.example.core.model.TokenCreate
import com.example.core.model.TokenList
import com.example.core.model.UrlValidator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiContractTest {
  private val json = PushBridgeJson.instance

  @Test
  fun `url validator enforces clean https origins`() {
    assertEquals(
      "https://pushbridge.example.workers.dev",
      UrlValidator.normalizeHttpsOrigin("  https://PushBridge.Example.workers.dev/  "),
    )
    assertNull(UrlValidator.normalizeHttpsOrigin("http://pushbridge.example.workers.dev"))
    assertNull(UrlValidator.normalizeHttpsOrigin("https://pushbridge.example.workers.dev/v1"))
    assertNull(UrlValidator.normalizeHttpsOrigin("https://pushbridge.example.workers.dev?a=1"))
    assertNull(UrlValidator.normalizeHttpsOrigin("https://user:pass@pushbridge.example.workers.dev"))
    assertTrue(
      UrlValidator.isSameOrigin(
        "https://pushbridge.example.workers.dev",
        "https://pushbridge.example.workers.dev/v1/messages",
      )
    )
    assertFalse(
      UrlValidator.isSameOrigin(
        "https://pushbridge.example.workers.dev",
        "https://evil.example.com/v1/messages",
      )
    )
  }

  @Test
  fun `health and pairing DTOs match v1 snake_case wire format`() {
    val health = json.decodeFromString<HealthResponse>("""{"ok":true,"version":"1","extra":"ignored"}""")
    assertTrue(health.ok)
    assertEquals("1", health.version)

    val pairReqJson =
      json.encodeToString(
        PairRequest(
          code = "PAIR123",
          installationId = "550e8400-e29b-41d4-a716-446655440000",
          fcmToken = "FCM_TOKEN",
          name = "Pixel",
        )
      )
    assertTrue(pairReqJson.contains(""""installation_id":"550e8400-e29b-41d4-a716-446655440000""""))
    assertTrue(pairReqJson.contains(""""fcm_token":"FCM_TOKEN""""))

    val pairRes =
      json.decodeFromString<PairResponse>("""{"device_id":"dev-1","management_token":"mgmt-1"}""")
    assertEquals("dev-1", pairRes.deviceId)
    assertEquals("mgmt-1", pairRes.managementToken)
  }

  @Test
  fun `publish request omits null fields and preserves metadata`() {
    val req =
      PublishRequest(
        title = "Build completed",
        priority = Priority.HIGH.wireValue,
        metadata = buildJsonObject { put("job", JsonPrimitive(42)) },
      )
    val encoded = json.encodeToString(req)
    assertTrue(encoded.contains(""""title":"Build completed""""))
    assertTrue(encoded.contains(""""priority":"high""""))
    assertTrue(encoded.contains(""""job":42"""))
    assertFalse(encoded.contains("subtitle"))
    assertFalse(encoded.contains("progress_max"))
  }

  @Test
  fun `fcm preview and message pagination decode cleanly`() {
    val preview =
      json.decodeFromString<FcmPreview>(
        """{"silent":false,"visibility":"private","progress":100,"progress_max":100,"group":"builds","timeout":300}"""
      )
    assertEquals(100, preview.progress)
    assertEquals(100, preview.progressMax)
    assertEquals("builds", preview.group)

    val pageJson =
      """
      {
        "items": [
          {
            "id": "550e8400-e29b-41d4-a716-446655440002",
            "device_id": "DEVICE_ID",
            "received_at": "2026-12-03T12:00:00Z",
            "status": "fcm_accepted",
            "payload": {
              "title": "Build completed",
              "subtitle": "All tests passed",
              "channel": "development",
              "metadata": {"job": 42}
            },
            "files": []
          }
        ],
        "next_cursor": null
      }
      """.trimIndent()
    val page = json.decodeFromString<MessagePage>(pageJson)
    assertEquals(1, page.items.size)
    assertEquals("Build completed", page.items.first().payload.title)
    assertNull(page.nextCursor)
  }

  @Test
  fun `token list, send response, receipt, and error envelope decode cleanly`() {
    val tokens =
      json.decodeFromString<TokenList>(
        """{"items":[{"id":"t1","name":"CI","masked_token":"pb_…1234","enabled":true,"allow_get":false,"expires_at":null,"rate_per_minute":20}]}"""
      )
    assertEquals("pb_…1234", tokens.items.first().maskedToken)

    val createJson = json.encodeToString(TokenCreate(name = "CI", allowGet = false, ratePerMinute = 20))
    assertTrue(createJson.contains(""""allow_get":false"""))
    assertTrue(createJson.contains(""""rate_per_minute":20"""))

    val send = json.decodeFromString<SendResponse>("""{"id":"uuid-1","status":"accepted"}""")
    assertEquals("accepted", send.status)

    val receipt = json.encodeToString(ReceiptRequest("opened", "evt-1", "2026-12-03T12:05:00Z"))
    assertTrue(receipt.contains(""""event_id":"evt-1""""))

    val err =
      json.decodeFromString<ApiError>(
        """{"error":{"code":"RATE_LIMITED","message":"Too many requests"},"request_id":"req-9"}"""
      )
    assertEquals("RATE_LIMITED", err.error.code)
    assertEquals("req-9", err.requestId)
    assertTrue(DeliveryState.ACKNOWLEDGED.rank > DeliveryState.OPENED.rank)
  }
}
