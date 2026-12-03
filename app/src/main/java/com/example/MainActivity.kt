package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.push.NotificationRenderer
import com.example.ui.MainViewModel
import com.example.ui.navigation.PushBridgeRoot

class MainActivity : ComponentActivity() {
  private val viewModel: MainViewModel by viewModels {
    MainViewModel.Factory((application as PushBridgeApp).container.repository)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val initialMessageId = intent?.getStringExtra(NotificationRenderer.EXTRA_MESSAGE_ID)
    if (!initialMessageId.isNullOrBlank()) {
      viewModel.markOpened(initialMessageId)
    }
    setContent {
      PushBridgeRoot(viewModel = viewModel, initialMessageId = initialMessageId)
    }
  }
}
