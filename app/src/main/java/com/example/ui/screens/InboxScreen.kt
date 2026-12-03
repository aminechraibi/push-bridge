package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.db.MessageEntity
import com.example.core.model.Priority
import com.example.core.model.UrlValidator
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.CopyableCodeBlock
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.components.copyTextToClipboard
import com.example.ui.components.openExternalHttpsUrl
import com.example.ui.theme.HighAmber
import com.example.ui.theme.HighAmberContainer
import com.example.ui.theme.UrgentRed
import com.example.ui.theme.UrgentRedContainer

private enum class InboxFilter {
  ALL,
  UNREAD,
  FAVORITES,
  ARCHIVED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
  uiState: MainUiState,
  viewModel: MainViewModel,
  onOpenOnboarding: () -> Unit,
  onOpenGuide: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var query by remember { mutableStateOf("") }
  var filter by remember { mutableStateOf(InboxFilter.ALL) }
  var selectedMessage by remember { mutableStateOf<MessageEntity?>(null) }

  val filteredMessages =
    remember(uiState.messages, query, filter) {
      val q = query.trim().lowercase()
      uiState.messages.filter { msg ->
        val matchesFilter =
          when (filter) {
            InboxFilter.ALL -> !msg.isArchived
            InboxFilter.UNREAD -> !msg.isRead && !msg.isArchived
            InboxFilter.FAVORITES -> msg.isFavorite && !msg.isArchived
            InboxFilter.ARCHIVED -> msg.isArchived
          }
        val matchesQuery =
          q.isEmpty() ||
            msg.title.lowercase().contains(q) ||
            (msg.subtitle?.lowercase()?.contains(q) == true) ||
            (msg.message?.lowercase()?.contains(q) == true) ||
            (msg.source?.lowercase()?.contains(q) == true) ||
            msg.channel.lowercase().contains(q)
        matchesFilter && matchesQuery
      }
    }

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.inbox_title), fontWeight = FontWeight.Bold)
          if (uiState.unreadCount > 0) {
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
              text = stringResource(R.string.inbox_unread_badge, uiState.unreadCount),
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      },
      actions = {
        if (uiState.settings.isPaired) {
          IconButton(
            onClick = { viewModel.syncInbox() },
            enabled = !uiState.isBusy,
            modifier = Modifier.testTag("inbox_sync_button"),
          ) {
            Icon(Icons.Filled.Sync, contentDescription = stringResource(R.string.action_sync))
          }
        }
      },
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!uiState.settings.isPaired) {
          item {
            SectionCard(title = stringResource(R.string.inbox_unpaired_banner_title)) {
              Text(
                text = stringResource(R.string.inbox_unpaired_banner_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(12.dp))
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = onOpenOnboarding,
                  modifier = Modifier.testTag("inbox_setup_device_button"),
                ) {
                  Text(stringResource(R.string.inbox_setup_cta))
                }
                OutlinedButton(
                  onClick = onOpenGuide,
                  modifier = Modifier.testTag("inbox_open_guide_button"),
                ) {
                  Text(stringResource(R.string.inbox_open_guide))
                }
              }
            }
          }
        }

        item {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.inbox_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
              if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }) {
                  Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                }
              }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("inbox_search_input"),
          )
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = filter == InboxFilter.ALL,
              onClick = { filter = InboxFilter.ALL },
              label = { Text(stringResource(R.string.inbox_filter_all)) },
              modifier = Modifier.testTag("inbox_filter_all"),
            )
            FilterChip(
              selected = filter == InboxFilter.UNREAD,
              onClick = { filter = InboxFilter.UNREAD },
              label = { Text(stringResource(R.string.inbox_filter_unread)) },
              modifier = Modifier.testTag("inbox_filter_unread"),
            )
            FilterChip(
              selected = filter == InboxFilter.FAVORITES,
              onClick = { filter = InboxFilter.FAVORITES },
              label = { Text(stringResource(R.string.inbox_filter_favorites)) },
              modifier = Modifier.testTag("inbox_filter_favorites"),
            )
            FilterChip(
              selected = filter == InboxFilter.ARCHIVED,
              onClick = { filter = InboxFilter.ARCHIVED },
              label = { Text(stringResource(R.string.inbox_filter_archived)) },
              modifier = Modifier.testTag("inbox_filter_archived"),
            )
          }
        }

        if (filteredMessages.isEmpty()) {
          item {
            SectionCard {
              Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Icon(
                  imageVector = Icons.Filled.NotificationsNone,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                  text = stringResource(R.string.inbox_empty_title),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = stringResource(R.string.inbox_empty_body),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(filteredMessages, key = { it.id }) { msg ->
            MessageCard(
              msg = msg,
              onOpen = {
                viewModel.markOpened(msg.id)
                selectedMessage = msg
              },
              onToggleFavorite = { viewModel.toggleFavorite(msg.id, !msg.isFavorite) },
              onToggleArchive = { viewModel.toggleArchived(msg.id, !msg.isArchived) },
            )
          }
        }
      }
    }
  }

  selectedMessage?.let { msg ->
    MessageDetailDialog(
      msg = msg,
      onDismiss = { selectedMessage = null },
      onAcknowledge = { viewModel.acknowledgeMessage(msg.id) },
      onToggleRead = { viewModel.toggleRead(msg.id, !msg.isRead) },
      onDelete = {
        viewModel.deleteMessage(msg.id)
        selectedMessage = null
      },
      onCopy = { copyTextToClipboard(context, msg.title, "${msg.title}\n${msg.subtitle ?: ""}\n${msg.message ?: ""}".trim()) },
      onShare = {
        val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, msg.title)
            putExtra(Intent.EXTRA_TEXT, listOfNotNull(msg.title, msg.subtitle, msg.message, msg.url).joinToString("\n"))
          }
        context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.action_share)))
      },
      onOpenUrl = { url -> openExternalHttpsUrl(context, url) },
    )
  }
}

@Composable
private fun MessageCard(
  msg: MessageEntity,
  onOpen: () -> Unit,
  onToggleFavorite: () -> Unit,
  onToggleArchive: () -> Unit,
) {
  val priority = Priority.fromWire(msg.priority)
  val (pillBg, pillFg) =
    when (priority) {
      Priority.URGENT -> UrgentRedContainer to UrgentRed
      Priority.HIGH -> HighAmberContainer to HighAmber
      Priority.NORMAL ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
      Priority.LOW ->
        MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

  SectionCard(modifier = Modifier.clickable(onClick = onOpen).testTag("message_card_${msg.id}")) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusPill(text = priority.wireValue.uppercase(), containerColor = pillBg, contentColor = pillFg)
        StatusPill(
          text = msg.channel,
          containerColor = MaterialTheme.colorScheme.surfaceVariant,
          contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!msg.source.isNullOrBlank()) {
          Text(
            text = msg.source,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Row {
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
          Icon(
            imageVector = if (msg.isFavorite) Icons.Filled.Star else Icons.Filled.StarOutline,
            contentDescription = stringResource(R.string.inbox_filter_favorites),
            tint = if (msg.isFavorite) HighAmber else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onToggleArchive, modifier = Modifier.size(48.dp)) {
          Icon(
            imageVector = Icons.Filled.Archive,
            contentDescription = stringResource(R.string.inbox_filter_archived),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = msg.title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = if (msg.isRead) FontWeight.Normal else FontWeight.Bold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    if (!msg.subtitle.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = msg.subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = "${msg.deliveryState} • ${msg.receivedAtIso}",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun MessageDetailDialog(
  msg: MessageEntity,
  onDismiss: () -> Unit,
  onAcknowledge: () -> Unit,
  onToggleRead: () -> Unit,
  onDelete: () -> Unit,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onOpenUrl: (String) -> Unit,
) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(msg.title) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (!msg.subtitle.isNullOrBlank()) {
          Text(msg.subtitle, style = MaterialTheme.typography.titleSmall)
        }
        if (!msg.message.isNullOrBlank()) {
          Text(msg.message, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
          text = "ID: ${msg.id}\nStatus: ${msg.deliveryState}\nServer Received: ${msg.receivedAtIso}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (UrlValidator.isSafeExternalHttpsUrl(msg.url)) {
          OutlinedButton(onClick = { onOpenUrl(msg.url!!) }) {
            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(msg.url!!)
          }
        }
        CopyableCodeBlock(code = msg.rawPayloadJson, context = context, label = "Payload JSON")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          IconButton(onClick = onCopy) {
            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_copy))
          }
          IconButton(onClick = onShare) {
            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share))
          }
          IconButton(onClick = onToggleRead) {
            Icon(Icons.Filled.MarkEmailRead, contentDescription = "Toggle read")
          }
          IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete")
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onAcknowledge) {
        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Acknowledge")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
    },
  )
}
