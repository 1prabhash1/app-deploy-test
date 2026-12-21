package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.KeyProvider
import com.example.ui.SessionController
import com.example.ui.screens.ActionModelPickerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.KeyEditorScreen
import com.example.ui.screens.ProviderPickerScreen
import com.example.ui.screens.RecentTapsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StardiveTheme

class MainActivity : ComponentActivity() {
    private val session: SessionController by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        setContent {
            StardiveTheme {
                val navController = rememberNavController()
                val state by session.uiState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    session.refreshEnvironmentState()
                }

                val requestPermissions = {
                    val perms = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    permissionLauncher.launch(perms.toTypedArray())
                }

                // Automatically exit secondary screens if a session begins.
                LaunchedEffect(state.canConfigure) {
                    if (!state.canConfigure && navController.currentDestination?.route != ROUTE_HOME) {
                        navController.popBackStack(ROUTE_HOME, inclusive = false)
                    }
                }

                NavHost(navController = navController, startDestination = ROUTE_HOME) {
                    composable(ROUTE_HOME) {
                        HomeScreen(
                            state = state,
                            catalog = session.catalog,
                            onTalkClick = {
                                if (!state.micPermissionGranted && state.canConfigure) {
                                    requestPermissions()
                                } else {
                                    session.toggleSession()
                                }
                            },
                            onCancelConfirm = { session.cancelActiveAction() },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onOpenActionPicker = { navController.navigate(ROUTE_ACTION_MODELS) },
                            onSelectVoice = { session.setVoiceChoice(it) },
                            onRequestMicPermission = requestPermissions,
                            onOpenAccessibilitySettings = { openAccessibilitySettings() },
                            onOpenOpenRouterKey = {
                                navController.navigate("key_editor/${KeyProvider.OPEN_ROUTER.name}")
                            },
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            state = state,
                            catalog = session.catalog,
                            onDone = { navController.popBackStack() },
                            onOpenKeyEditor = { provider ->
                                navController.navigate("key_editor/${provider.name}")
                            },
                            onOpenActionPicker = { navController.navigate(ROUTE_ACTION_MODELS) },
                            onSelectVoice = { session.setVoiceChoice(it) },
                            onSetSkipCountdowns = { session.setSkipActionCountdowns(it) },
                            onOpenRecentTaps = { navController.navigate(ROUTE_RECENT_TAPS) },
                            onOpenAccessibilitySettings = { openAccessibilitySettings() },
                            onOpenOverlaySettings = { openOverlaySettings() },
                            onRequestMicPermission = requestPermissions,
                        )
                    }

                    composable(
                        route = "key_editor/{provider}",
                        arguments = listOf(navArgument("provider") { type = NavType.StringType }),
                    ) { entry ->
                        val providerName = entry.arguments?.getString("provider") ?: KeyProvider.OPEN_ROUTER.name
                        val provider = runCatching { KeyProvider.valueOf(providerName) }
                            .getOrDefault(KeyProvider.OPEN_ROUTER)
                        val saved = if (provider == KeyProvider.OPEN_ROUTER) state.openRouterSaved else state.sonioxSaved
                        KeyEditorScreen(
                            provider = provider,
                            initiallySaved = saved,
                            readExistingKey = { session.secretStore.get(provider.account) },
                            onSaveKey = { key -> session.saveApiKey(provider, key) },
                            onRemoveKey = { session.removeApiKey(provider) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(ROUTE_ACTION_MODELS) {
                        ActionModelPickerScreen(
                            catalog = session.catalog,
                            currentChoice = state.actionChoice,
                            onSelectChoice = { session.setActionChoice(it) },
                            onOpenProviderPicker = { navController.navigate(ROUTE_PROVIDERS) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(ROUTE_PROVIDERS) {
                        ProviderPickerScreen(
                            catalog = session.catalog,
                            choice = state.actionChoice,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(ROUTE_RECENT_TAPS) {
                        RecentTapsScreen(
                            taps = state.recentTaps,
                            onClear = { session.clearTaps() },
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        session.refreshEnvironmentState()
    }

    private fun openAccessibilitySettings() {
        startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }

    companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_ACTION_MODELS = "action_models"
        const val ROUTE_PROVIDERS = "providers"
        const val ROUTE_RECENT_TAPS = "recent_taps"
    }
}
