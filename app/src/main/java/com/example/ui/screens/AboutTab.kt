package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import com.example.R
import com.example.core.model.ApiConstants
import com.example.ui.components.SectionCard
import com.example.ui.components.openExternalHttpsUrl

private const val KOFI_URL = "https://ko-fi.com/P5P21ZQGK2"

@Composable
fun AboutTab() {
  val context = LocalContext.current
  val versionInfo =
    remember(context) {
      val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
      val vName = info?.versionName ?: "unknown"
      val vCode = info?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
      "$vName (build $vCode)"
    }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
          painter = painterResource(R.drawable.ic_pushbridge_logo_1796306048611),
          contentDescription = stringResource(R.string.app_name),
          modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = stringResource(R.string.app_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Spacer(modifier = Modifier.height(14.dp))
      InfoRow(stringResource(R.string.about_version_label), versionInfo)
      InfoRow(stringResource(R.string.about_api_label), "v${ApiConstants.API_VERSION}")
      InfoRow(stringResource(R.string.about_build_label), BuildConfig.BUILD_TYPE)
      InfoRow("Application ID", BuildConfig.APPLICATION_ID)
    }

    SectionCard(title = stringResource(R.string.about_privacy_title)) {
      Text(
        text = stringResource(R.string.about_privacy_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    // Mandatory Support Section (zero network fetch on open; ACTION_VIEW only on tap)
    SectionCard(title = stringResource(R.string.support_heading)) {
      Text(
        text = stringResource(R.string.support_copy),
        style = MaterialTheme.typography.bodyMedium,
      )
      Spacer(modifier = Modifier.height(12.dp))
      val buttonDesc = stringResource(R.string.support_button_label)
      Button(
        onClick = { openExternalHttpsUrl(context, KOFI_URL) },
        colors =
          ButtonDefaults.buttonColors(
            containerColor = Color(0xFFFF5E5B),
            contentColor = Color.White,
          ),
        modifier =
          Modifier.fillMaxWidth()
            .height(52.dp)
            .semantics { contentDescription = buttonDesc }
            .testTag("about_support_kofi_button"),
      ) {
        Icon(Icons.Filled.Coffee, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = buttonDesc,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = KOFI_URL,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    SectionCard(title = stringResource(R.string.about_licenses_title)) {
      val deps =
        listOf(
          "Kotlin & kotlinx.serialization — Apache 2.0",
          "Jetpack Compose, Navigation, Room, DataStore, WorkManager — Apache 2.0",
          "OkHttp — Apache 2.0",
          "Coil — Apache 2.0",
          "Firebase Cloud Messaging Android SDK — Apache 2.0",
        )
      deps.forEach { dep ->
        Text(
          text = "• $dep",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
      }
      Spacer(modifier = Modifier.height(6.dp))
      TextButton(
        onClick = { openExternalHttpsUrl(context, "https://firebase.google.com/docs/cloud-messaging/android/get-started") }
      ) {
        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Firebase Cloud Messaging Android Docs")
      }
    }
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
    )
  }
}
