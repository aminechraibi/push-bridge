package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.push.NotificationChannels
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.components.openExternalHttpsUrl
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer

private data class GuideStepData(
  val id: String,
  val number: Int,
  val title: String,
  val isDeveloperStep: Boolean,
  val summary: String,
  val commands: List<String> = emptyList(),
  val docLinks: List<Pair<String, String>> = emptyList(),
  val targetTabIndex: Int? = null,
  val targetTabLabel: String? = null,
  val autoVerified: Boolean = false,
)

@Composable
fun SetupGuideTab(
  uiState: MainUiState,
  viewModel: MainViewModel,
  onNavigateTab: (Int) -> Unit,
  onOpenAndroidNotificationSettings: () -> Unit,
) {
  val context = LocalContext.current
  val origin = uiState.settings.backendBaseUrl.ifBlank { "https://pushbridge.YOUR_SUBDOMAIN.workers.dev" }
  var includeStoredToken by remember { mutableStateOf(false) }
  val storedPubToken =
    remember(includeStoredToken, uiState.settings.backendBaseUrl) {
      if (includeStoredToken) viewModel.getStoredPublisherToken() else null
    }
  val displayToken = storedPubToken ?: "YOUR_TOKEN"
  val notifGranted = NotificationChannels.hasNotificationPermission(context)

  val steps =
    remember(uiState, origin, displayToken, notifGranted) {
      listOf(
        GuideStepData(
          id = "step_1_firebase",
          number = 1,
          title = "Firebase (FCM Client Config)",
          isDeveloperStep = true,
          summary =
            "Create a Firebase project and register an Android app with exact application ID com.pushbridge.app (unless customized). Download google-services.json into app/ before building the APK, and enable FCM HTTP v1 in the same project. FCM client configuration is build-time, not an editable runtime setting.",
          docLinks =
            listOf(
              "Firebase Console" to "https://console.firebase.google.com/",
              "FCM Android Docs" to "https://firebase.google.com/docs/cloud-messaging/android/get-started",
            ),
          autoVerified = uiState.firebaseDiagnostics.isConfigured,
        ),
        GuideStepData(
          id = "step_2_backend_prep",
          number = 2,
          title = "Backend Preparation (Cloudflare & D1)",
          isDeveloperStep = true,
          summary =
            "Use the separate PushBridge backend repository. Install Node.js LTS, run npm ci, sign in to Cloudflare, create D1, and paste the returned database ID into wrangler.jsonc. Keep all service-account keys and admin secrets on the PC/backend only.",
          commands =
            listOf(
              "npm ci\nnpx wrangler login\nnpx wrangler d1 create pushbridge-db"
            ),
        ),
        GuideStepData(
          id = "step_3_deploy_worker",
          number = 3,
          title = "Deploy Worker & Secrets",
          isDeveloperStep = true,
          summary =
            "Apply D1 migrations, upload backend secrets (FCM_SERVICE_ACCOUNT_JSON, ADMIN_TOKEN, TOKEN_PEPPER), and deploy. Optional R2 setup is only needed if file uploads are enabled; direct HTTPS image URLs require no R2. Account requirements, quotas, and charges may change.",
          commands =
            listOf(
              """
              npx wrangler d1 migrations apply pushbridge-db --remote
              npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON
              npx wrangler secret put ADMIN_TOKEN
              npx wrangler secret put TOKEN_PEPPER
              npx wrangler deploy
              """.trimIndent()
            ),
          docLinks =
            listOf(
              "Cloudflare Workers Docs" to "https://developers.cloudflare.com/workers/",
              "Cloudflare D1 Docs" to "https://developers.cloudflare.com/d1/",
            ),
        ),
        GuideStepData(
          id = "step_4_configure_phone",
          number = 4,
          title = "Configure Worker URL on Phone",
          isDeveloperStep = false,
          summary =
            "Copy the deployed HTTPS Worker origin from Wrangler output into Settings > Connection and tap Test Connection. It calls GET /health without transmitting credentials and expects {\"ok\":true,\"version\":\"1\"}.",
          targetTabIndex = 0,
          targetTabLabel = "Open Connection Settings",
          autoVerified = uiState.settings.lastHealthOk,
        ),
        GuideStepData(
          id = "step_5_pair_device",
          number = 5,
          title = "Pair Device (10-Min Code)",
          isDeveloperStep = false,
          summary =
            "On the backend PC set PUSHBRIDGE_ADMIN_TOKEN temporarily in your shell environment and generate a one-time pairing code (valid 10 minutes, single use). Enter the code in Settings > Device & Pairing, name your device, and grant notification permission. Never enter the admin token in Android.",
          commands =
            listOf(
              "node scripts/pair.mjs $origin"
            ),
          targetTabIndex = 1,
          targetTabLabel = "Open Device & Pairing",
          autoVerified = uiState.settings.isPaired && notifGranted,
        ),
        GuideStepData(
          id = "step_6_publisher_token",
          number = 6,
          title = "Create Publisher Token",
          isDeveloperStep = false,
          summary =
            "Open Settings > API & Tokens, create a named publisher token, and copy the returned pb_ secret once. GET /v1/send is disabled unless explicitly opted in for that token, because GET query parameters can leak tokens in URLs, proxies, and link previews.",
          targetTabIndex = 3,
          targetTabLabel = "Open API & Tokens",
        ),
        GuideStepData(
          id = "step_7_first_push",
          number = 7,
          title = "Send First Notification & Verify",
          isDeveloperStep = false,
          summary =
            "Send a POST JSON (or PowerShell / multipart / opt-in GET) request. HTTP 202 means the Worker accepted the payload for FCM submission, not proof of delivery; verify arrival in the notification shade, Inbox entry, and receipt status.",
          commands =
            listOf(
              """
              curl -X POST '$origin/v1/send' \
                -H 'Authorization: Bearer $displayToken' \
                -H 'Content-Type: application/json' \
                -d '{"title":"Test","subtitle":"PushBridge is connected"}'
              """.trimIndent(),
              """
              Invoke-RestMethod -Method Post -Uri '$origin/v1/send' `
                -Headers @{ Authorization = 'Bearer $displayToken' } `
                -ContentType 'application/json' `
                -Body '{"title":"Test","subtitle":"PushBridge is connected"}'
              """.trimIndent(),
            ),
        ),
        GuideStepData(
          id = "step_8_troubleshooting",
          number = 8,
          title = "Troubleshooting & Limits",
          isDeveloperStep = false,
          summary =
            "Check: (1) HTTPS Worker URL has no path/query/trailing slash; (2) GET /health passes; (3) google-services.json matches the backend Firebase project; (4) pairing code has not expired (10 min); (5) pb_ token is active and GET is opted in if used; (6) HTTP 429 respects Retry-After; (7) R2 enabled if uploading files; (8) Android notification permission & channel importance are enabled; (9) offline/Doze/force-stop can delay or block FCM until manual Inbox sync.",
          targetTabIndex = 0,
          targetTabLabel = "Open Connection Diagnostics",
        ),
      )
    }

  var expandedId by remember { mutableStateOf<String?>("step_1_firebase") }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard {
      Text(
        text = stringResource(R.string.guide_header),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = stringResource(R.string.guide_subheader),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (uiState.settings.storePublisherTokenOptIn && viewModel.getStoredPublisherToken() != null) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Insert locally stored publisher token in Step 7 (avoid sharing screen/output)",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
          )
          Switch(
            checked = includeStoredToken,
            onCheckedChange = { includeStoredToken = it },
          )
        }
      }
    }

    steps.forEach { step ->
      val expanded = expandedId == step.id
      val manuallyDone = step.id in uiState.settings.completedGuideSteps
      SectionCard(
        modifier =
          Modifier.clickable { expandedId = if (expanded) null else step.id }
            .testTag("guide_step_${step.number}")
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              StatusPill(
                text =
                  if (step.isDeveloperStep) stringResource(R.string.guide_role_developer)
                  else stringResource(R.string.guide_role_user),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              if (step.autoVerified) {
                StatusPill(
                  text = stringResource(R.string.guide_verified),
                  containerColor = SuccessGreenContainer,
                  contentColor = SuccessGreen,
                )
              }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "${step.number}. ${step.title}",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (step.autoVerified || manuallyDone) {
              Icon(
                Icons.Filled.CheckCircle,
                contentDescription = stringResource(R.string.guide_verified),
                tint = SuccessGreen,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
            }
            Icon(
              imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
              contentDescription = null,
            )
          }
        }

        AnimatedVisibility(visible = expanded) {
          Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = step.summary,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            step.commands.forEachIndexed { idx, cmd ->
              CopyableCodeBlock(
                code = cmd,
                context = context,
                label = "Step ${step.number} Command ${idx + 1}",
                testTag = "guide_copy_${step.number}_$idx",
              )
            }
            step.docLinks.forEach { (label, url) ->
              TextButton(onClick = { openExternalHttpsUrl(context, url) }) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(label)
              }
            }
            if (step.targetTabIndex != null && step.targetTabLabel != null) {
              OutlinedButton(onClick = { onNavigateTab(step.targetTabIndex) }) {
                Text(step.targetTabLabel)
              }
            }
            if (step.number == 8) {
              OutlinedButton(onClick = onOpenAndroidNotificationSettings) {
                Text(stringResource(R.string.notif_open_system_settings))
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = manuallyDone,
                onCheckedChange = { viewModel.toggleGuideStep(step.id, it) },
              )
              Text(
                text = stringResource(R.string.guide_mark_done),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
        }
      }
    }
  }
}
