package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.actionmodels.VoiceChoice
import com.example.core.protocol.AgentPhase
import com.example.data.ActionCatalog
import com.example.ui.SessionUiState
import com.example.ui.components.LevelBar
import com.example.ui.components.ModelPickersCard
import com.example.ui.components.StatusChip
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.HorizonCyan
import com.example.ui.theme.Obsidian
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberContainer
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceSlate

@Composable
fun HomeScreen(
    state: SessionUiState,
    catalog: ActionCatalog,
    onTalkClick: () -> Unit,
    onCancelConfirm: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenActionPicker: () -> Unit,
    onSelectVoice: (VoiceChoice) -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOpenRouterKey: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian),
    ) {
        // Atmospheric orbital horizon hero backdrop at top.
        Image(
            painter = painterResource(id = R.drawable.img_horizon),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .align(Alignment.TopCenter),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(252.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Obsidian.copy(alpha = 0.45f),
                        0.55f to Obsidian.copy(alpha = 0.55f),
                        1.0f to Obsidian,
                    )
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // Top bar with centered wordmark & 48dp Settings button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(4.dp))
                    val subtitle = if (state.isRunning || state.isStarting) {
                        val cd = state.status.countdown
                        if (cd != null) "${state.status.label} · ${cd}s" else state.status.label
                    } else {
                        stringResource(R.string.tagline_idle)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            state.status.phase == AgentPhase.CONFIRMING -> SignalAmber
                            state.status.phase == AgentPhase.ERROR -> SignalCrimson
                            state.isRunning -> HorizonCyan
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    enabled = state.canConfigure,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(CircleShape)
                        .background(SurfaceSlate.copy(alpha = 0.72f))
                        .testTag("settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            // Live waveform level bar
            LevelBar(
                level = state.level,
                active = state.isRunning,
                modifier = Modifier.padding(horizontal = 40.dp, vertical = 10.dp),
            )

            // Readiness status chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                StatusChip(
                    label = if (state.openRouterSaved) "API Key" else "Add Key",
                    ready = state.openRouterSaved,
                    onClick = onOpenOpenRouterKey,
                    modifier = Modifier.testTag("status_key_chip"),
                )
                StatusChip(
                    label = if (state.accessibilityConnected) "Control On" else "Enable Control",
                    ready = state.accessibilityConnected,
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.testTag("status_accessibility_chip"),
                )
                StatusChip(
                    label = if (state.micPermissionGranted) "Mic Ready" else "Allow Mic",
                    ready = state.micPermissionGranted,
                    onClick = onRequestMicPermission,
                    modifier = Modifier.testTag("status_mic_chip"),
                )
            }

            // Scrollable body: Risk countdown banner, Model pickers, Live transcript feed
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.status.phase == AgentPhase.CONFIRMING && state.status.countdown != null) {
                    item {
                        Surface(
                            color = SignalAmberContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, SignalAmber.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Running in ${state.status.countdown}s",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SignalAmber,
                                    )
                                    Text(
                                        text = state.status.detail,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                TextButton(onClick = onCancelConfirm) {
                                    Text(
                                        text = stringResource(R.string.action_cancel),
                                        color = SignalAmber,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }

                item {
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

                if (state.utterances.isEmpty() && state.heard.isEmpty()) {
                    item {
                        Surface(
                            color = SurfaceSlate.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, BorderSubtle.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MicOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = "Spoken instructions appear here. Try “Open Calculator and multiply five by five” or “Scroll down”.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                itemsIndexed(state.utterances.reversed()) { idx, text ->
                    val isLatest = idx == 0 && state.isRunning
                    Surface(
                        color = if (isLatest) SurfaceSlate else SurfaceSlate.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (isLatest) HorizonCyan.copy(alpha = 0.45f) else BorderSubtle.copy(alpha = 0.55f),
                                RoundedCornerShape(14.dp),
                            ),
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }

                if (state.isRunning && state.heard.isNotEmpty() && state.heard != state.utterances.lastOrNull()) {
                    item {
                        Text(
                            text = state.heard,
                            style = MaterialTheme.typography.bodyLarge,
                            color = HorizonCyan.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                if (state.isRunning && state.status.detail.isNotEmpty() && state.status.phase == AgentPhase.ACTING) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(SignalEmerald),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${state.status.label} · ${state.status.detail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalEmerald,
                            )
                        }
                    }
                }
            }

            // Problem banner
            AnimatedVisibility(visible = state.problem.isNotEmpty()) {
                Surface(
                    color = SignalCrimsonContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .border(1.dp, SignalCrimson.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                ) {
                    Text(
                        text = state.problem,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SignalCrimson,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // Primary Talk / Stop CTA
            val buttonLabel = when {
                state.isStarting -> stringResource(R.string.action_cancel)
                state.isStopping -> stringResource(R.string.action_stopping)
                state.isRunning -> stringResource(R.string.action_stop)
                else -> stringResource(R.string.action_talk)
            }
            val activeSession = state.isRunning || state.isStarting
            Button(
                onClick = onTalkClick,
                enabled = !state.isStopping,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (activeSession) SignalCrimson else HorizonCyan,
                    contentColor = if (activeSession) Color.White else Obsidian,
                ),
                contentPadding = PaddingValues(vertical = 18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .testTag("talk_button"),
            ) {
                Icon(
                    imageVector = if (activeSession) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
