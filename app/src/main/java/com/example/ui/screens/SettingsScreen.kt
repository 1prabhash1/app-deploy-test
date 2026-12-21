package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.actionmodels.VoiceChoice
import com.example.data.ActionCatalog
import com.example.data.KeyProvider
import com.example.ui.SessionUiState
import com.example.ui.components.ModelPickersCard
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HorizonCyan
import com.example.ui.theme.Obsidian
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceSlate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SessionUiState,
    catalog: ActionCatalog,
    onDone: () -> Unit,
    onOpenKeyEditor: (KeyProvider) -> Unit,
    onOpenActionPicker: () -> Unit,
    onSelectVoice: (VoiceChoice) -> Unit,
    onSetSkipCountdowns: (Boolean) -> Unit,
    onOpenRecentTaps: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
) {
    var showingWarning by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Obsidian,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.action_settings)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeepSpace,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
                actions = {
                    TextButton(
                        onClick = onDone,
                        modifier = Modifier.testTag("settings_done_button"),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = HorizonCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_done), color = HorizonCyan, fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // API Keys
            item {
                SectionBlock(
                    title = stringResource(R.string.section_api_keys),
                    footer = stringResource(R.string.keys_stored_notice),
                    footerIcon = {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                    },
                ) {
                    Surface(
                        color = SurfaceSlate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
                    ) {
                        Column {
                            ProviderRow(
                                provider = KeyProvider.OPEN_ROUTER,
                                saved = state.openRouterSaved,
                                onClick = { onOpenKeyEditor(KeyProvider.OPEN_ROUTER) },
                            )
                            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f), modifier = Modifier.padding(start = 62.dp))
                            ProviderRow(
                                provider = KeyProvider.SONIOX,
                                saved = state.sonioxSaved,
                                onClick = { onOpenKeyEditor(KeyProvider.SONIOX) },
                            )
                        }
                    }
                }
            }

            // Models
            item {
                SectionBlock(title = stringResource(R.string.section_models)) {
                    ModelPickersCard(
                        actionChoice = state.actionChoice,
                        voiceChoice = state.voiceChoice,
                        catalog = catalog,
                        enabled = state.canConfigure,
                        isRunning = state.isRunning,
                        onOpenActionPicker = onOpenActionPicker,
                        onSelectVoice = onSelectVoice,
                    )
                }
            }

            // Permissions & Control
            item {
                SectionBlock(
                    title = stringResource(R.string.section_system),
                    footer = "Enable Stardive Voice Control so Stardive can read the screen and perform taps, swipes, and typing.",
                ) {
                    Surface(
                        color = SurfaceSlate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
                    ) {
                        Column {
                            SystemRow(
                                icon = Icons.Rounded.AccessibilityNew,
                                title = "Accessibility Control",
                                status = if (state.accessibilityConnected) "Enabled" else "Turn On",
                                ready = state.accessibilityConnected,
                                onClick = onOpenAccessibilitySettings,
                                testTag = "settings_accessibility_row",
                            )
                            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f), modifier = Modifier.padding(start = 52.dp))
                            SystemRow(
                                icon = Icons.Rounded.Mic,
                                title = "Microphone",
                                status = if (state.micPermissionGranted) "Allowed" else "Allow",
                                ready = state.micPermissionGranted,
                                onClick = onRequestMicPermission,
                                testTag = "settings_mic_row",
                            )
                            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f), modifier = Modifier.padding(start = 52.dp))
                            SystemRow(
                                icon = Icons.Rounded.Layers,
                                title = "Floating Status Pill",
                                status = if (state.overlayPermissionGranted) "Enabled" else "Optional",
                                ready = state.overlayPermissionGranted,
                                onClick = onOpenOverlaySettings,
                                testTag = "settings_overlay_row",
                            )
                        }
                    }
                }
            }

            // Safety
            item {
                SectionBlock(
                    title = stringResource(R.string.section_safety),
                    footer = if (state.skipActionCountdowns) {
                        stringResource(R.string.countdown_off_hint)
                    } else {
                        stringResource(R.string.countdown_on_hint)
                    },
                ) {
                    Surface(
                        color = SurfaceSlate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.label_skip_countdowns),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = state.skipActionCountdowns,
                                onCheckedChange = { skip ->
                                    if (skip) showingWarning = true else onSetSkipCountdowns(false)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = SignalAmber,
                                    checkedThumbColor = Obsidian,
                                ),
                                modifier = Modifier.testTag("skip_countdowns_switch"),
                            )
                        }
                    }
                }
            }

            // Diagnostics
            item {
                SectionBlock(title = stringResource(R.string.section_diagnostics)) {
                    Surface(
                        color = SurfaceSlate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { onOpenRecentTaps() }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("recent_taps_row"),
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = HorizonCyan, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.label_recent_taps),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.recentTaps.isNotEmpty()) {
                                Text(
                                    text = "${state.recentTaps.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 6.dp),
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showingWarning) {
        AlertDialog(
            onDismissRequest = { showingWarning = false },
            containerColor = DeepSpace,
            title = { Text(stringResource(R.string.skip_warning_title)) },
            text = { Text(stringResource(R.string.skip_warning_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showingWarning = false
                        onSetSkipCountdowns(true)
                    },
                ) {
                    Text(stringResource(R.string.skip_warning_confirm), color = SignalCrimson, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showingWarning = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SectionBlock(
    title: String,
    footer: String? = null,
    footerIcon: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        content()
        if (footer != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                footerIcon?.invoke()
                Text(
                    text = footer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProviderRow(
    provider: KeyProvider,
    saved: Boolean,
    onClick: () -> Unit,
) {
    val badgeColor = if (provider == KeyProvider.OPEN_ROUTER) HorizonCyan else AuroraIndigo
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("provider_row_${provider.name.lowercase()}"),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(badgeColor.copy(alpha = 0.2f)),
        ) {
            Icon(
                imageVector = if (provider == KeyProvider.OPEN_ROUTER) Icons.Rounded.AltRoute else Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(provider.displayName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(provider.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (saved) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SignalEmerald, modifier = Modifier.size(16.dp))
                Text("Saved", style = MaterialTheme.typography.labelLarge, color = SignalEmerald)
            }
        } else {
            Text("Add", style = MaterialTheme.typography.labelLarge, color = HorizonCyan)
        }
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SystemRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    status: String,
    ready: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
    ) {
        Icon(icon, contentDescription = null, tint = if (ready) SignalEmerald else Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(status, style = MaterialTheme.typography.labelLarge, color = if (ready) SignalEmerald else HorizonCyan)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}
