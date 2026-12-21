package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.KeyProvider
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HorizonCyan
import com.example.ui.theme.Obsidian
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceSlate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyEditorScreen(
    provider: KeyProvider,
    initiallySaved: Boolean,
    readExistingKey: () -> String?,
    onSaveKey: (String) -> Boolean,
    onRemoveKey: () -> Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var saved by remember { mutableStateOf(initiallySaved) }
    var draft by remember { mutableStateOf("") }
    var replacing by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<KeyProvider.Check?>(null) }
    var confirmingRemove by remember { mutableStateOf(false) }
    var storageError by remember { mutableStateOf<String?>(null) }

    val editing = !saved || replacing
    val cleanedInput = KeyProvider.cleaned(draft)

    Scaffold(
        containerColor = Obsidian,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            TopAppBar(
                title = { Text(provider.displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeepSpace,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Surface(
                color = SurfaceSlate,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "API KEY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (editing) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                draft = it
                                checkResult = null
                                storageError = null
                            },
                            label = { Text(if (replacing) "New API key" else "Paste API key") },
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { reveal = !reveal }) {
                                    Icon(
                                        imageVector = if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (reveal) "Hide key" else "Show key",
                                    )
                                }
                            },
                            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            isError = draft.isNotEmpty() && cleanedInput == null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("key_input"),
                        )
                        if (draft.isNotEmpty() && cleanedInput == null) {
                            Text(
                                text = "Enter a single key without spaces.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SignalCrimson,
                            )
                        }
                        Button(
                            onClick = {
                                val value = cleanedInput ?: return@Button
                                if (onSaveKey(value)) {
                                    saved = true
                                    draft = ""
                                    replacing = false
                                    checkResult = null
                                } else {
                                    storageError = "Couldn’t save the key securely. Try again."
                                }
                            },
                            enabled = cleanedInput != null && checkResult != KeyProvider.Check.REJECTED && !testing,
                            colors = ButtonDefaults.buttonColors(containerColor = HorizonCyan, contentColor = Obsidian),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("save_key_button"),
                        ) {
                            Text(if (replacing) "Save Replacement" else "Save Key", fontWeight = FontWeight.SemiBold)
                        }
                        if (replacing) {
                            TextButton(
                                onClick = {
                                    draft = ""
                                    replacing = false
                                    checkResult = null
                                },
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            ) {
                                Text("Cancel Replacement")
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SignalEmerald)
                            Text("Saved in Android Keystore", style = MaterialTheme.typography.titleMedium, color = SignalEmerald)
                        }
                        OutlinedButton(
                            onClick = {
                                checkResult = null
                                replacing = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Replace Key")
                        }
                    }
                }
            }

            // Test Connection
            Surface(
                color = SurfaceSlate,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !testing && (!editing || cleanedInput != null)) {
                                val keyToTest = if (editing) cleanedInput else readExistingKey()
                                if (keyToTest.isNullOrBlank()) {
                                    storageError = "Couldn’t read the saved key. Try again."
                                    return@clickable
                                }
                                checkResult = null
                                testing = true
                                scope.launch {
                                    checkResult = provider.check(keyToTest)
                                    testing = false
                                }
                            }
                            .testTag("test_key_button"),
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, tint = HorizonCyan)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Test Connection",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = HorizonCyan)
                        }
                    }
                    checkResult?.let { result ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                imageVector = if (result.ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (result.ok) SignalEmerald else SignalAmber,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (result.ok) SignalEmerald else SignalAmber,
                            )
                        }
                    }
                    Text(
                        text = "Checks the key with ${provider.displayName} without sending audio or screenshots.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Links & Removal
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
                            .clickable {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(provider.dashboardUrl)))
                            }
                            .padding(horizontal = 16.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = HorizonCyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Get API key from ${provider.displayName}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = HorizonCyan,
                        )
                    }

                    if (!editing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { confirmingRemove = true }
                                .padding(horizontal = 16.dp)
                                .testTag("remove_key_button"),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = SignalCrimson, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Remove Key",
                                style = MaterialTheme.typography.bodyLarge,
                                color = SignalCrimson,
                            )
                        }
                    }
                }
            }

            storageError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodyMedium, color = SignalCrimson)
            }
        }
    }

    if (confirmingRemove) {
        AlertDialog(
            onDismissRequest = { confirmingRemove = false },
            containerColor = DeepSpace,
            title = { Text("Remove ${provider.displayName} key?") },
            text = { Text("This deletes the key from this device. It won’t revoke it at ${provider.displayName}.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingRemove = false
                        if (onRemoveKey()) {
                            saved = false
                            draft = ""
                            replacing = false
                            checkResult = null
                        } else {
                            storageError = "Couldn’t remove the key. Try again."
                        }
                    },
                ) {
                    Text("Remove", color = SignalCrimson, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRemove = false }) { Text("Cancel") }
            },
        )
    }
}
