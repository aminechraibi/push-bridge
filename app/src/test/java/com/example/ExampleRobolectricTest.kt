package com.example

import android.app.NotificationManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.datastore.PushBridgeSettings
import com.example.push.NotificationChannels
import com.example.ui.screens.AboutTab
import com.example.ui.theme.PushBridgeTheme
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {
  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `app name and notification channels are configured`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("PushBridge", context.getString(R.string.app_name))

    NotificationChannels.ensureChannelsCreated(context)
    val nm = context.getSystemService(NotificationManager::class.java)
    assertNotNull(nm.getNotificationChannel(NotificationChannels.CHANNEL_URGENT))
    assertNotNull(nm.getNotificationChannel(NotificationChannels.CHANNEL_NORMAL))
    assertNotNull(nm.getNotificationChannel(NotificationChannels.CHANNEL_SILENT))
  }

  @Test
  fun `quiet hours handles overnight window`() {
    val settings =
      PushBridgeSettings(
        quietHoursEnabled = true,
        quietStart = "22:00",
        quietEnd = "07:00",
        quietTimezone = "UTC",
      )
    val lateNight = ZonedDateTime.of(2026, 12, 3, 23, 30, 0, 0, ZoneOffset.UTC)
    val midday = ZonedDateTime.of(2026, 12, 3, 12, 0, 0, 0, ZoneOffset.UTC)
    assertTrue(NotificationChannels.isWithinQuietHours(settings, lateNight))
    assertFalse(NotificationChannels.isWithinQuietHours(settings, midday))
  }

  @Test
  fun `about tab renders version and kofi support button offline`() {
    composeTestRule.setContent {
      PushBridgeTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          AboutTab()
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithText("Found this useful? A coffee goes a long way ☕")
      .performScrollTo()
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("about_support_kofi_button")
      .performScrollTo()
      .assertIsDisplayed()
  }
}
