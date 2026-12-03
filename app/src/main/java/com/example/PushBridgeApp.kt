package com.example

import android.app.Application
import com.example.core.datastore.SettingsStore
import com.example.core.db.PushBridgeDatabase
import com.example.core.network.PushBridgeApiClient
import com.example.core.repository.PushBridgeRepository
import com.example.core.security.CredentialStore
import com.example.push.NotificationChannels

class AppContainer(application: Application) {
  private val settingsStore = SettingsStore(application)
  private val credentialStore = CredentialStore(application)
  private val database = PushBridgeDatabase.getInstance(application)
  private val apiClient = PushBridgeApiClient()

  val repository =
    PushBridgeRepository(
      context = application,
      settingsStore = settingsStore,
      credentialStore = credentialStore,
      db = database,
      apiClient = apiClient,
    )
}

class PushBridgeApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    NotificationChannels.ensureChannelsCreated(this)
  }
}
