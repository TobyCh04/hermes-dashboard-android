package com.hermes.dashboard.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndpointSettingsScreen(
    uiState: EndpointSettingsUiState,
    onEndpointChanged: (String) -> Unit,
    onSaveAndTest: () -> Unit,
    onOpenDashboard: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Hermes Dashboard") })
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Endpoint settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Connect directly to the dashboard origin protected by your Tailnet. " +
                    "There is no separate app login.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            EndpointInputCard(
                uiState = uiState,
                onEndpointChanged = onEndpointChanged,
                onSaveAndTest = onSaveAndTest,
            )

            ConnectionStatusCard(connectionState = uiState.connectionState)

            if (uiState.savedOrigin != null) {
                OutlinedButton(
                    onClick = onOpenDashboard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text("Open dashboard")
                }
            }

            Text(
                text = "Tailscale membership and ACLs remain the access boundary. HTTPS is " +
                    "recommended; a protected MagicDNS HTTP origin with port 8099 is also supported.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EndpointInputCard(
    uiState: EndpointSettingsUiState,
    onEndpointChanged: (String) -> Unit,
    onSaveAndTest: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Tailnet dashboard origin",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Paste a full origin, or enter only the MagicDNS hostname to bootstrap HTTPS.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = uiState.input,
                onValueChange = onEndpointChanged,
                modifier = Modifier.fillMaxWidth(),
                enabled = uiState.connectionState !is ConnectionState.Checking,
                label = { Text("MagicDNS hostname or origin") },
                placeholder = { Text("coordinator.example.ts.net") },
                singleLine = true,
                isError = uiState.validationMessage != null,
                supportingText = {
                    Text(
                        uiState.validationMessage
                            ?: "Examples: https://host.tailnet.ts.net or http://host.tailnet.ts.net:8099",
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSaveAndTest() }),
            )
            Button(
                onClick = onSaveAndTest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                enabled = uiState.storedEndpointLoaded &&
                    uiState.connectionState !is ConnectionState.Checking,
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) {
                if (uiState.connectionState is ConnectionState.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    Text("Testing connection…")
                } else {
                    Text("Save & test connection")
                }
            }
            uiState.savedOrigin?.let { savedOrigin ->
                Text(
                    text = "Saved on this device: $savedOrigin",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatusCard(connectionState: ConnectionState) {
    val presentation = when (connectionState) {
        ConnectionState.NotChecked -> StatusPresentation(
            title = "Not tested",
            detail = "Save the origin to check the dashboard API.",
            color = MaterialTheme.colorScheme.outline,
        )

        ConnectionState.Checking -> StatusPresentation(
            title = "Checking",
            detail = "Contacting /api/projects through the configured origin.",
            color = MaterialTheme.colorScheme.primary,
        )

        ConnectionState.Healthy -> StatusPresentation(
            title = "Healthy",
            detail = "The dashboard API responded successfully.",
            color = HealthyGreen,
        )

        is ConnectionState.Unavailable -> StatusPresentation(
            title = "Unavailable",
            detail = connectionState.message,
            color = MaterialTheme.colorScheme.error,
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(12.dp)
                    .background(presentation.color, CircleShape),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = presentation.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = presentation.color,
                )
                Text(
                    text = presentation.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class StatusPresentation(
    val title: String,
    val detail: String,
    val color: Color,
)

private val HealthyGreen = Color(0xFF2E7D32)
