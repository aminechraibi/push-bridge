package com.example.push

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.PushBridgeApp
import com.example.core.model.Priority
import com.example.core.model.Visibility
import com.example.core.network.ApiResult
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

object SyncScheduler {
  private val networkConstraints =
    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

  fun enqueueFcmTokenSync(context: Context) {
    val req =
      OneTimeWorkRequestBuilder<FcmTokenSyncWorker>()
        .setConstraints(networkConstraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context)
      .enqueueUniqueWork("pb_fcm_token_sync", ExistingWorkPolicy.REPLACE, req)
  }

  fun enqueueFetchMessage(context: Context, messageId: String) {
    val req =
      OneTimeWorkRequestBuilder<FetchMessageWorker>()
        .setInputData(workDataOf(FetchMessageWorker.KEY_MESSAGE_ID to messageId))
        .setConstraints(networkConstraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context)
      .enqueueUniqueWork("pb_fetch_$messageId", ExistingWorkPolicy.KEEP, req)
  }

  fun enqueueInboxSync(context: Context) {
    val req =
      OneTimeWorkRequestBuilder<InboxSyncWorker>()
        .setConstraints(networkConstraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context)
      .enqueueUniqueWork("pb_inbox_sync", ExistingWorkPolicy.KEEP, req)
  }

  fun enqueueOutboxFlush(context: Context) {
    val req =
      OneTimeWorkRequestBuilder<OutboxFlushWorker>()
        .setConstraints(networkConstraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context)
      .enqueueUniqueWork("pb_outbox_flush", ExistingWorkPolicy.KEEP, req)
  }
}

class FcmTokenSyncWorker(appContext: Context, params: WorkerParameters) :
  CoroutineWorker(appContext, params) {
  override suspend fun doWork(): Result {
    if (runAttemptCount >= 5) return Result.failure()
    val app = applicationContext as? PushBridgeApp ?: return Result.failure()
    val repo = app.container.repository
    val settings = repo.settingsFlow.first()
    if (!settings.isPaired || !settings.pendingFcmSync || settings.fcmToken.isBlank()) {
      return Result.success()
    }
    return when (val res = repo.syncDevicePatch(syncFcm = true)) {
      is ApiResult.Success -> Result.success()
      is ApiResult.HttpError -> if (res.isTransient) Result.retry() else Result.failure()
      is ApiResult.NetworkError -> Result.retry()
    }
  }
}

class FetchMessageWorker(appContext: Context, params: WorkerParameters) :
  CoroutineWorker(appContext, params) {
  override suspend fun doWork(): Result {
    if (runAttemptCount >= 5) return Result.failure()
    val messageId = inputData.getString(KEY_MESSAGE_ID) ?: return Result.failure()
    val app = applicationContext as? PushBridgeApp ?: return Result.failure()
    val repo = app.container.repository
    val settings = repo.settingsFlow.first()
    if (!settings.isPaired) return Result.success()

    val fetchRes = repo.fetchAndStoreFullMessage(messageId)
    repo.flushEventOutbox()

    return when (fetchRes) {
      is ApiResult.Success -> {
        val p = fetchRes.data.payload
        NotificationRenderer.postNotification(
          context = applicationContext,
          settings = settings,
          messageId = fetchRes.data.id,
          title = p.title,
          subtitle = p.subtitle,
          body = p.message,
          source = p.source,
          priority = Priority.fromWire(p.priority),
          visibility = Visibility.fromWire(p.visibility),
          silent = p.silent ?: false,
          persistent = p.persistent ?: false,
          tag = p.tag,
          groupKey = p.group,
          progress = p.progress,
          progressMax = p.progressMax,
          indeterminate = p.indeterminate ?: false,
          timeoutSeconds = p.timeout,
          url = p.url,
          actions = p.actions.orEmpty(),
          onlyAlertOnce = true,
        )
        Result.success()
      }
      is ApiResult.HttpError -> if (fetchRes.isTransient) Result.retry() else Result.failure()
      is ApiResult.NetworkError -> Result.retry()
    }
  }

  companion object {
    const val KEY_MESSAGE_ID = "message_id"
  }
}

class InboxSyncWorker(appContext: Context, params: WorkerParameters) :
  CoroutineWorker(appContext, params) {
  override suspend fun doWork(): Result {
    if (runAttemptCount >= 4) return Result.failure()
    val app = applicationContext as? PushBridgeApp ?: return Result.failure()
    val repo = app.container.repository
    if (!repo.settingsFlow.first().isPaired) return Result.success()
    val syncRes = repo.syncInboxPages()
    repo.flushEventOutbox()
    return when (syncRes) {
      is ApiResult.Success -> Result.success()
      is ApiResult.HttpError -> if (syncRes.isTransient) Result.retry() else Result.failure()
      is ApiResult.NetworkError -> Result.retry()
    }
  }
}

class OutboxFlushWorker(appContext: Context, params: WorkerParameters) :
  CoroutineWorker(appContext, params) {
  override suspend fun doWork(): Result {
    if (runAttemptCount >= 5) return Result.failure()
    val app = applicationContext as? PushBridgeApp ?: return Result.failure()
    val ok = app.container.repository.flushEventOutbox()
    return if (ok) Result.success() else Result.retry()
  }
}
