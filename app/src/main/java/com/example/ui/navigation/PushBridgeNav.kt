package com.example.ui.navigation

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.core.datastore.AppLanguage
import com.example.ui.MainViewModel
import com.example.ui.screens.BuilderScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SettingsTabItem
import com.example.ui.theme.PushBridgeTheme
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable object InboxRoute
@Serializable object BuilderRoute
@Serializable data class SettingsRoute(val initialTab: Int = 0)
@Serializable object OnboardingRoute

@Composable
fun PushBridgeRoot(
  viewModel: MainViewModel,
  initialMessageId: String? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val baseContext = LocalContext.current

  val localizedContext =
    remember(baseContext, uiState.settings.language) {
      createLocalizedContext(baseContext, uiState.settings.language)
    }
  val layoutDirection =
    when (uiState.settings.language) {
      AppLanguage.AR -> LayoutDirection.Rtl
      AppLanguage.EN, AppLanguage.FR -> LayoutDirection.Ltr
      AppLanguage.SYSTEM ->
        if (Locale.getDefault().language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    }

  CompositionLocalProvider(
    LocalContext provides localizedContext,
    LocalLayoutDirection provides layoutDirection,
  ) {
    PushBridgeTheme(themeMode = uiState.settings.themeMode) {
      val navController = rememberNavController()
      val backStackEntry by navController.currentBackStackEntryAsState()
      val currentDest = backStackEntry?.destination
      val showBottomChrome = currentDest?.hasRoute<OnboardingRoute>() != true

      val startDest: Any =
        if (uiState.settings.isPaired || uiState.settings.onboardingSkipped || initialMessageId != null) {
          InboxRoute
        } else {
          OnboardingRoute
        }

      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
          contentWindowInsets = WindowInsets.safeDrawing,
          bottomBar = {
            if (showBottomChrome && !useRail) {
              NavigationBar {
                NavigationBarItem(
                  selected = currentDest?.hasRoute<InboxRoute>() == true,
                  onClick = {
                    navController.navigate(InboxRoute) {
                      popUpTo(InboxRoute) { inclusive = true }
                      launchSingleTop = true
                    }
                  },
                  icon = { Icon(Icons.Filled.Inbox, contentDescription = null) },
                  label = { Text(localizedContext.getString(R.string.nav_inbox)) },
                  modifier = Modifier.testTag("nav_inbox"),
                )
                NavigationBarItem(
                  selected = currentDest?.hasRoute<BuilderRoute>() == true,
                  onClick = {
                    navController.navigate(BuilderRoute) { launchSingleTop = true }
                  },
                  icon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                  label = { Text(localizedContext.getString(R.string.nav_builder)) },
                  modifier = Modifier.testTag("nav_builder"),
                )
                NavigationBarItem(
                  selected = currentDest?.hasRoute<SettingsRoute>() == true,
                  onClick = {
                    navController.navigate(SettingsRoute(0)) { launchSingleTop = true }
                  },
                  icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                  label = { Text(localizedContext.getString(R.string.nav_settings)) },
                  modifier = Modifier.testTag("nav_settings"),
                )
              }
            }
          },
        ) { innerPadding ->
          Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (showBottomChrome && useRail) {
              NavigationRail {
                NavigationRailItem(
                  selected = currentDest?.hasRoute<InboxRoute>() == true,
                  onClick = {
                    navController.navigate(InboxRoute) {
                      popUpTo(InboxRoute) { inclusive = true }
                      launchSingleTop = true
                    }
                  },
                  icon = { Icon(Icons.Filled.Inbox, contentDescription = null) },
                  label = { Text(stringResource(R.string.nav_inbox)) },
                  modifier = Modifier.testTag("nav_rail_inbox"),
                )
                NavigationRailItem(
                  selected = currentDest?.hasRoute<BuilderRoute>() == true,
                  onClick = {
                    navController.navigate(BuilderRoute) { launchSingleTop = true }
                  },
                  icon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                  label = { Text(stringResource(R.string.nav_builder)) },
                  modifier = Modifier.testTag("nav_rail_builder"),
                )
                NavigationRailItem(
                  selected = currentDest?.hasRoute<SettingsRoute>() == true,
                  onClick = {
                    navController.navigate(SettingsRoute(0)) { launchSingleTop = true }
                  },
                  icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                  label = { Text(stringResource(R.string.nav_settings)) },
                  modifier = Modifier.testTag("nav_rail_settings"),
                )
              }
            }

            NavHost(
              navController = navController,
              startDestination = startDest,
              modifier = Modifier.weight(1f).fillMaxSize(),
            ) {
              composable<InboxRoute> {
                InboxScreen(
                  uiState = uiState,
                  viewModel = viewModel,
                  onOpenOnboarding = { navController.navigate(OnboardingRoute) },
                  onOpenGuide = {
                    navController.navigate(SettingsRoute(SettingsTabItem.SETUP_GUIDE.index))
                  },
                )
              }
              composable<BuilderRoute> {
                BuilderScreen(uiState = uiState, viewModel = viewModel)
              }
              composable<SettingsRoute> { entry ->
                val route = entry.toRoute<SettingsRoute>()
                SettingsScreen(
                  uiState = uiState,
                  viewModel = viewModel,
                  initialTab = route.initialTab,
                )
              }
              composable<OnboardingRoute> {
                OnboardingScreen(
                  uiState = uiState,
                  viewModel = viewModel,
                  onOpenGuide = {
                    navController.navigate(SettingsRoute(SettingsTabItem.SETUP_GUIDE.index))
                  },
                  onOpenAbout = {
                    navController.navigate(SettingsRoute(SettingsTabItem.ABOUT.index))
                  },
                  onFinished = {
                    navController.navigate(InboxRoute) {
                      popUpTo(OnboardingRoute) { inclusive = true }
                    }
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun createLocalizedContext(base: Context, language: AppLanguage): Context {
  val locale =
    when (language) {
      AppLanguage.SYSTEM -> return base
      AppLanguage.EN -> Locale.ENGLISH
      AppLanguage.FR -> Locale.FRENCH
      AppLanguage.AR -> Locale("ar")
    }
  val config = Configuration(base.resources.configuration)
  config.setLocale(locale)
  config.setLayoutDirection(locale)
  return base.createConfigurationContext(config)
}
