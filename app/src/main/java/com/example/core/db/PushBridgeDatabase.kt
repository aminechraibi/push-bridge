package com.example.core.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    MessageEntity::class,
    EventOutboxEntity::class,
    TokenSummaryEntity::class,
    SyncCursorEntity::class,
    ChannelConfigEntity::class,
  ],
  version = 1,
  exportSchema = false,
)
abstract class PushBridgeDatabase : RoomDatabase() {
  abstract fun messageDao(): MessageDao
  abstract fun outboxDao(): OutboxDao
  abstract fun tokenDao(): TokenDao
  abstract fun syncCursorDao(): SyncCursorDao
  abstract fun channelConfigDao(): ChannelConfigDao

  companion object {
    @Volatile private var INSTANCE: PushBridgeDatabase? = null

    fun getInstance(context: Context): PushBridgeDatabase =
      INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                PushBridgeDatabase::class.java,
                "pushbridge.db",
              )
              .build()
              .also { INSTANCE = it }
        }
  }
}
