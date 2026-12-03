package com.example.push

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.PushBridgeApp
import com.example.core.model.ActionType
import com.example.core.model.ReceiptEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val messageId = intent.getStringExtra(EXTRA_MESSAGE_ID) ?: return
    val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
    val notifTag = intent.getStringExtra(EXTRA_NOTIF_TAG)
    val actionType = ActionType.fromWire(intent.getStringExtra(EXTRA_ACTION_TYPE))

    val app = context.applicationContext as? PushBridgeApp ?: return
    val pendingResult = goAsync()

    CoroutineScope(Dispatchers.IO).launch {
      try {
        when (actionType) {
          ActionType.COPY -> {
            val value = intent.getStringExtra(EXTRA_COPY_VALUE).orEmpty()
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("PushBridge", value))
          }
          ActionType.ACKNOWLEDGE -> {
            app.container.repository.queueReceiptEvent(messageId, ReceiptEventType.ACKNOWLEDGED)
            SyncScheduler.enqueueOutboxFlush(context)
            NotificationManagerCompat.from(context).cancel(notifTag, notifId)
          }
          ActionType.DISMISS -> {
            app.container.repository.markRead(messageId, true)
            NotificationManagerCompat.from(context).cancel(notifTag, notifId)
          }
          ActionType.OPEN_URL, ActionType.UNKNOWN -> Unit
        }
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    const val EXTRA_MESSAGE_ID = "extra_message_id"
    const val EXTRA_NOTIF_ID = "extra_notif_id"
    const val EXTRA_NOTIF_TAG = "extra_notif_tag"
    const val EXTRA_ACTION_TYPE = "extra_action_type"
    const val EXTRA_COPY_VALUE = "extra_copy_value"
  }
}
