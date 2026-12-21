package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.actionmodels.ActionChoice
import com.example.core.actionmodels.ActionPreset
import com.example.core.actionmodels.OpenRouterRouting
import com.example.data.ActionCatalog
import com.example.data.CatalogModel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HorizonCyan
import com.example.ui.theme.Obsidian
import com.example.ui.theme.StarGold
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionModelPickerScreen(
    catalog: ActionCatalog,
    currentChoice: ActionChoice,
    onSelectChoice: (ActionChoice) -> Unit,
    onOpenProviderPicker: () -> Unit,
    onBack: () -> Unit,
) {
    val models by catalog.models.collectAsState()
    val favorites by catalog.favorites.collectAsState()
    val routing by catalog.routing.collectAsState()
    val loading by catalog.loading.collectAsState()
    val providerOverrides by catalog.providerOverrides.collectAsState()
    val effortOverrides by catalog.effortOverrides.collectAsState()

    var query by remember { mutableStateOf("") }
    var showRoutingMenu by remember { mutableStateOf(false) }
    var showEffortMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        catalog.refresh()
    }

    val filtered = remember(models, query) {
        if (query.isBlank()) models else models.filter { it.matches(query) }
    }
    val recommendedIds = remember { ActionPreset.entries.map { it.id }.toSet() }
    val pinnedModels = filtered.filter { it.id in favorites }
    val recommended = recommendedIds.map { catalog.model(it) }.filter { it.matches(query) }
    val selectedModel = catalog.model(currentChoice.primaryId)
    val selectedProvider = providerOverrides[currentChoice.primaryId]
    val selectedEffort = effortOverrides[currentChoice.primaryId]

    Scaffold(
        containerColor = Obsidian,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            TopAppBar(
                title = { Text("Action model") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { scope.launch { catalog.refresh() } },
                        enabled = !loading,
                        modifier = Modifier.testTag("refresh_catalog_button"),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = HorizonCyan)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh catalog")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeepSpace,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search models or providers") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("model_search_input"),
                )
            }

            if (query.isBlank()) {
                item {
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
                                .heightIn(min = 64.dp)
                                .clickable {
                                    onSelectChoice(ActionChoice.Automatic)
                                    onBack()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("model_automatic_row"),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Automatic", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "DeepSeek V4.1 Flash, then GPT-6.1 Terra fallback",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (currentChoice == ActionChoice.Automatic) {
                                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = HorizonCyan)
                            }
                        }
                    }
                }

                // Routing / Provider / Reasoning preferences
                item {
                    Surface(
                        color = SurfaceSlate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
                    ) {
                        Column {
                            Box {
                                PickerRow(
                                    label = "Routing",
                                    value = routing.title,
                                    onClick = { showRoutingMenu = true },
                                )
                                DropdownMenu(
                                    expanded = showRoutingMenu,
                                    onDismissRequest = { showRoutingMenu = false },
                                    containerColor = SurfaceElevated,
                                ) {
                                    OpenRouterRouting.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    option.title,
                                                    color = if (option == routing) HorizonCyan else MaterialTheme.colorScheme.onSurface,
                                                )
                                            },
                                            trailingIcon = if (option == routing) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = HorizonCyan, modifier = Modifier.size(18.dp)) }
                                            } else null,
                                            onClick = {
                                                catalog.setRouting(option)
                                                showRoutingMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f))
                            PickerRow(
                                label = "Provider",
                                value = selectedProvider ?: "Use routing preference",
                                onClick = onOpenProviderPicker,
                            )
                            if (selectedModel.efforts.isNotEmpty()) {
                                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f))
                                Box {
                                    PickerRow(
                                        label = "Reasoning",
                                        value = selectedEffort?.replaceFirstChar { it.uppercase() } ?: "Model default",
                                        onClick = { showEffortMenu = true },
                                    )
                                    DropdownMenu(
                                        expanded = showEffortMenu,
                                        onDismissRequest = { showEffortMenu = false },
                                        containerColor = SurfaceElevated,
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Model default") },
                                            onClick = {
                                                catalog.setEffort(null, currentChoice)
                                                showEffortMenu = false
                                            },
                                        )
                                        selectedModel.efforts.forEach { effort ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (effort == "none") "Off" else effort.replaceFirstChar { it.uppercase() },
                                                        color = if (effort == selectedEffort) HorizonCyan else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                },
                                                onClick = {
                                                    catalog.setEffort(effort, currentChoice)
                                                    showEffortMenu = false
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

            if (pinnedModels.isNotEmpty()) {
                item { SectionHeader("FAVORITES") }
                items(pinnedModels, key = { "fav_${it.id}" }) { model ->
                    ModelRow(
                        model = model,
                        selected = currentChoice == ActionChoice.Model(model.id),
                        pinned = true,
                        onSelect = {
                            onSelectChoice(ActionChoice.Model(model.id))
                            onBack()
                        },
                        onTogglePin = { catalog.toggleFavorite(model.id) },
                    )
                }
            }

            if (recommended.isNotEmpty()) {
                item { SectionHeader("RECOMMENDED") }
                items(recommended, key = { "rec_${it.id}" }) { model ->
                    ModelRow(
                        model = model,
                        selected = currentChoice == ActionChoice.Model(model.id),
                        pinned = model.id in favorites,
                        onSelect = {
                            onSelectChoice(ActionChoice.Model(model.id))
                            onBack()
                        },
                        onTogglePin = { catalog.toggleFavorite(model.id) },
                    )
                }
            }

            item { SectionHeader("ALL VISION MODELS (${filtered.size})") }
            items(filtered, key = { "all_${it.id}" }) { model ->
                ModelRow(
                    model = model,
                    selected = currentChoice == ActionChoice.Model(model.id),
                    pinned = model.id in favorites,
                    onSelect = {
                        onSelectChoice(ActionChoice.Model(model.id))
                        onBack()
                    },
                    onTogglePin = { catalog.toggleFavorite(model.id) },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
    )
}

@Composable
private fun PickerRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.labelLarge,
            color = HorizonCyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ModelRow(
    model: CatalogModel,
    selected: Boolean,
    pinned: Boolean,
    onSelect: () -> Unit,
    onTogglePin: () -> Unit,
) {
    Surface(
        color = SurfaceSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (selected) HorizonCyan.copy(alpha = 0.65f) else BorderSubtle.copy(alpha = 0.65f),
                RoundedCornerShape(14.dp),
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(onClick = onSelect)
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = model.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${model.provider}  ·  ${model.inputPrice} in / ${model.outputPrice} out",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = HorizonCyan, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onTogglePin) {
                Icon(
                    imageVector = if (pinned) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (pinned) "Unpin ${model.name}" else "Pin ${model.name}",
                    tint = if (pinned) StarGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
