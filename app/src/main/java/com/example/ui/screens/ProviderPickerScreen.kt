package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.example.core.actionmodels.ActionChoice
import com.example.data.ActionCatalog
import com.example.data.ProviderEndpoint
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HorizonCyan
import com.example.ui.theme.Obsidian
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SurfaceSlate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderPickerScreen(
    catalog: ActionCatalog,
    choice: ActionChoice,
    onBack: () -> Unit,
) {
    val routing by catalog.routing.collectAsState()
    val overrides by catalog.providerOverrides.collectAsState()
    val selectedTag = overrides[choice.primaryId]

    var endpoints by remember { mutableStateOf<List<ProviderEndpoint>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        loading = true
        endpoints = catalog.fetchEndpoints(choice.primaryId)
        loading = false
    }

    LaunchedEffect(choice.primaryId) { load() }

    val visible = endpoints.filter {
        query.isBlank() || "${it.name} ${it.id} ${it.tier}".contains(query, ignoreCase = true)
    }

    Scaffold(
        containerColor = Obsidian,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            TopAppBar(
                title = { Text("Provider") },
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search providers or tiers") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                EndpointRow(
                    title = "Use routing preference",
                    detail = routing.title,
                    tier = "default",
                    selected = selectedTag == null,
                    onClick = {
                        catalog.setProvider(null, choice)
                        onBack()
                    },
                )
            }
            item {
                Text(
                    text = "Choosing a provider overrides routing for this model. Rates are USD per 1M tokens.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (loading) {
                item {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                    ) {
                        CircularProgressIndicator(color = HorizonCyan)
                        Spacer(Modifier.width(12.dp))
                        Text("Loading providers…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else if (visible.isEmpty()) {
                item {
                    TextButton(onClick = { scope.launch { load() } }) {
                        Text("Providers unavailable. Retry", color = HorizonCyan)
                    }
                }
            } else {
                items(visible, key = { it.id }) { ep ->
                    EndpointRow(
                        title = ep.name,
                        detail = "${ep.id}  ·  ${ep.rates}",
                        tier = ep.tier,
                        selected = selectedTag == ep.id,
                        onClick = {
                            catalog.setProvider(ep.id, choice)
                            onBack()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EndpointRow(
    title: String,
    detail: String,
    tier: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = SurfaceSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (selected) HorizonCyan.copy(alpha = 0.6f) else BorderSubtle, RoundedCornerShape(14.dp)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    if (tier != "default") {
                        Text(tier.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = SignalAmber)
                    }
                }
                Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = HorizonCyan)
            }
        }
    }
}
