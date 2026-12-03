package com.example.core.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
  @Query(
    """
    SELECT * FROM messages
    WHERE backendOrigin = :origin AND deviceId = :deviceId
    ORDER BY receivedAtEpochMs DESC
    """
  )
  fun observeMessages(origin: String, deviceId: String): Flow<List<MessageEntity>>

  @Query(
    """
    SELECT COUNT(*) FROM messages
    WHERE backendOrigin = :origin AND deviceId = :deviceId AND isRead = 0 AND isArchived = 0
    """
  )
  fun observeUnreadCount(origin: String, deviceId: String): Flow<Int>

  @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): MessageEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: MessageEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(entities: List<MessageEntity>)

  @Query("UPDATE messages SET isRead = :isRead WHERE id = :id")
  suspend fun setRead(id: String, isRead: Boolean)

  @Query("UPDATE messages SET isArchived = :archived WHERE id = :id")
  suspend fun setArchived(id: String, archived: Boolean)

  @Query("UPDATE messages SET isFavorite = :favorite WHERE id = :id")
  suspend fun setFavorite(id: String, favorite: Boolean)

  @Query("DELETE FROM messages WHERE id = :id")
  suspend fun deleteById(id: String)

  @Query("DELETE FROM messages WHERE backendOrigin = :origin")
  suspend fun deleteForOrigin(origin: String)

  @Query("DELETE FROM messages")
  suspend fun clearAll()

  @Query(
    """
    DELETE FROM messages
    WHERE backendOrigin = :origin AND deviceId = :deviceId
      AND receivedAtEpochMs < :cutoffEpochMs AND isFavorite = 0
    """
  )
  suspend fun pruneOlderThan(origin: String, deviceId: String, cutoffEpochMs: Long): Int
}

@Dao
interface OutboxDao {
  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertIfAbsent(event: EventOutboxEntity)

  @Query("SELECT * FROM event_outbox WHERE backendOrigin = :origin ORDER BY createdAtEpochMs ASC LIMIT 50")
  suspend fun pendingForOrigin(origin: String): List<EventOutboxEntity>

  @Query("DELETE FROM event_outbox WHERE eventId = :eventId")
  suspend fun deleteByEventId(eventId: String)

  @Query("UPDATE event_outbox SET attemptCount = attemptCount + 1, lastError = :error WHERE eventId = :eventId")
  suspend fun recordFailure(eventId: String, error: String)

  @Query("DELETE FROM event_outbox")
  suspend fun clearAll()
}

@Dao
interface TokenDao {
  @Query(
    """
    SELECT * FROM token_summaries
    WHERE backendOrigin = :origin AND deviceId = :deviceId
    ORDER BY name ASC
    """
  )
  fun observeTokens(origin: String, deviceId: String): Flow<List<TokenSummaryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(tokens: List<TokenSummaryEntity>)

  @Query("DELETE FROM token_summaries WHERE backendOrigin = :origin AND deviceId = :deviceId")
  suspend fun clearForScope(origin: String, deviceId: String)

  @Query("DELETE FROM token_summaries WHERE id = :id")
  suspend fun deleteById(id: String)

  @Query("DELETE FROM token_summaries")
  suspend fun clearAll()
}

@Dao
interface SyncCursorDao {
  @Query("SELECT * FROM sync_cursors WHERE scopeKey = :scopeKey LIMIT 1")
  suspend fun get(scopeKey: String): SyncCursorEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(cursor: SyncCursorEntity)

  @Query("DELETE FROM sync_cursors")
  suspend fun clearAll()
}

@Dao
interface ChannelConfigDao {
  @Query("SELECT * FROM channel_configs ORDER BY channelSlug ASC")
  fun observeAll(): Flow<List<ChannelConfigEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(config: ChannelConfigEntity)
}
