package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.actionmodels.ActionChoice
import com.example.core.actionmodels.OpenRouterSpeechModel
import com.example.core.actionmodels.VoiceChoice
import com.example.data.ActionCatalog
import com.example.ui.theme.AuroraIndigo
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.HorizonCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate

@Composable
fun LevelBar(
    level: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val animatedLevel by animateFloatAsState(
        targetValue = if (active) level.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 90),
        label = "mic_level",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f)),
    ) {
        val fraction = if (active) maxOf(0.04f, animatedLevel) else 0.0f
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(listOf(AuroraIndigo, HorizonCyan))
                    ),
            )
        }
    }
}

@Composable
fun ModelPickersCard(
    actionChoice: ActionChoice,
    voiceChoice: VoiceChoice,
    catalog: ActionCatalog,
    enabled: Boolean,
    isRunning: Boolean,
    onOpenActionPicker: () -> Unit,
    onSelectVoice: (VoiceChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actionTitle = when (actionChoice) {
        ActionChoice.Automatic -> "Automatic"
        is ActionChoice.Model -> catalog.model(actionChoice.id).name
    }
    var showVoiceMenu by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        Surface(
            color = SurfaceSlate,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(enabled = enabled) { onOpenActionPicker() }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("action_model_row"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = if (enabled) HorizonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Actions",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = actionTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (enabled) HorizonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Choose action model",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                HorizontalDivider(
                    color = BorderSubtle.copy(alpha = 0.65f),
                    modifier = Modifier.padding(start = 48.dp),
                )

                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(enabled = enabled) { showVoiceMenu = true }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("voice_model_row"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = if (enabled) AuroraIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Voice input",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = voiceChoice.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (enabled) AuroraIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Choose voice input",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = showVoiceMenu,
                        onDismissRequest = { showVoiceMenu = false },
                        containerColor = SurfaceElevated,
                    ) {
                        val primaries = listOf(VoiceChoice.Automatic, VoiceChoice.Soniox, VoiceChoice.AndroidSpeech)
                        primaries.forEach { choice ->
                            VoiceMenuItem(
                                label = choice.title,
                                selected = choice == voiceChoice,
                                onClick = {
                                    onSelectVoice(choice)
                                    showVoiceMenu = false
                                },
                            )
                        }
                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "OPENROUTER · LIVE (ALPHA)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        OpenRouterSpeechModel.entries.filter { it.isLive }.forEach { model ->
                            val choice = VoiceChoice.OpenRouter(model)
                            VoiceMenuItem(
                                label = choice.title,
                                selected = choice == voiceChoice,
                                onClick = {
                                    onSelectVoice(choice)
                                    showVoiceMenu = false
                                },
                            )
                        }
                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "OPENROUTER · AFTER A PAUSE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        OpenRouterSpeechModel.entries.filter { !it.isLive }.forEach { model ->
                            val choice = VoiceChoice.OpenRouter(model)
                            VoiceMenuItem(
                                label = choice.title,
                                selected = choice == voiceChoice,
                                onClick = {
                                    onSelectVoice(choice)
                                    showVoiceMenu = false
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        val hint = if (isRunning) {
            "Stop the session to change models."
        } else {
            when (voiceChoice) {
                VoiceChoice.Automatic -> "Automatic uses Soniox when a key is available, otherwise Android Speech."
                VoiceChoice.AndroidSpeech -> "Android Speech uses on-device recognition when available."
                VoiceChoice.Soniox -> "Live streaming transcription with your Soniox key."
                is VoiceChoice.OpenRouter -> if (voiceChoice.model.isLive) {
                    "Live audio goes to OpenRouter. Requires Realtime alpha access and bills while connected."
                } else {
                    "OpenRouter transcribes each command after you pause. Use Stop for an immediate halt."
                }
            }
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

@Composable
private fun VoiceMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) HorizonCyan else MaterialTheme.colorScheme.onSurface,
            )
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = HorizonCyan,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else null,
        onClick = onClick,
    )
}

@Composable
fun StatusChip(
    label: String,
    ready: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = if (ready) Color(0xFF34D399) else SignalAmber
    Surface(
        color = SurfaceSlate,
        shape = CircleShape,
        modifier = modifier
            .heightIn(min = 40.dp)
            .border(1.dp, if (ready) BorderSubtle else SignalAmber.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
