package studio.oo1.buttons

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt
import studio.oo1.buttons.ui.theme.ButtonsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EdgeButtonStore.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            ButtonsTheme {
                EdgeButtonsScreen()
            }
        }
    }
}

@Composable
private fun EdgeButtonsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by EdgeButtonStore.state.collectAsState()
    var serviceEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val leftTotalDp = settings.totalHeightDp(EdgeSide.LEFT)
    val rightTotalDp = settings.totalHeightDp(EdgeSide.RIGHT)

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "buttons",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                item {
                    ServiceStatusCard(
                        enabled = serviceEnabled,
                        onOpenSettings = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    )
                }

                item {
                    EdgeLimitSummary(leftDp = leftTotalDp, rightDp = rightTotalDp)
                }

                item {
                    GlobalSettingsCard(settings = settings)
                }

                items(items = settings.buttons, key = { it.id }) { button ->
                    EdgeButtonCard(
                        button = button,
                        onUpdate = { transform ->
                            EdgeButtonStore.updateButton(button.id, transform)
                        }
                    )
                }

                item {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(onClick = { EdgeButtonStore.resetDefaults() }) {
                            Text(text = "reset defaults")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceStatusCard(
    enabled: Boolean,
    onOpenSettings: () -> Unit
) {
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (enabled) "service active" else "service disabled",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (enabled) {
                        "swipe inward from each edge zone"
                    } else {
                        "enable buttons in accessibility settings"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.padding(horizontal = 6.dp))
            Button(onClick = onOpenSettings) {
                Text(text = if (enabled) "settings" else "enable")
            }
        }
    }
}

@Composable
private fun EdgeLimitSummary(leftDp: Int, rightDp: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val leftColor = if (leftDp > MAX_EDGE_EXCLUSION_DP) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
        val rightColor = if (rightDp > MAX_EDGE_EXCLUSION_DP) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
        Text(
            text = "left edge: $leftDp / $MAX_EDGE_EXCLUSION_DP dp",
            style = MaterialTheme.typography.bodySmall,
            color = leftColor
        )
        Text(
            text = "right edge: $rightDp / $MAX_EDGE_EXCLUSION_DP dp",
            style = MaterialTheme.typography.bodySmall,
            color = rightColor
        )
    }
}

@Composable
private fun PrecisionSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementEnabled: Boolean,
    incrementEnabled: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalIconButton(
            onClick = onDecrement,
            enabled = decrementEnabled,
            modifier = Modifier.size(36.dp)
        ) {
            Text(text = "−", style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.weight(1f)
        )
        FilledTonalIconButton(
            onClick = onIncrement,
            enabled = incrementEnabled,
            modifier = Modifier.size(36.dp)
        ) {
            Text(text = "+", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun GlobalSettingsCard(settings: EdgeButtonSettings) {
    val opacityPercent = (settings.indicatorOpacity * 100).roundToInt()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "zone width: ${settings.widthDp} dp",
                style = MaterialTheme.typography.bodyMedium
            )
            PrecisionSlider(
                value = settings.widthDp.toFloat(),
                onValueChange = { EdgeButtonStore.updateWidthDp(it.roundToInt()) },
                valueRange = 16f..48f,
                onDecrement = { EdgeButtonStore.updateWidthDp(settings.widthDp - 1) },
                onIncrement = { EdgeButtonStore.updateWidthDp(settings.widthDp + 1) },
                decrementEnabled = settings.widthDp > 16,
                incrementEnabled = settings.widthDp < 48
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "show edge bars",
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = settings.showIndicator,
                    onCheckedChange = { EdgeButtonStore.updateShowIndicator(it) }
                )
            }

            if (settings.showIndicator) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "bar opacity: $opacityPercent%",
                    style = MaterialTheme.typography.bodyMedium
                )
                PrecisionSlider(
                    value = settings.indicatorOpacity,
                    onValueChange = { EdgeButtonStore.updateIndicatorOpacity(it) },
                    valueRange = 0.05f..1.0f,
                    onDecrement = { EdgeButtonStore.updateIndicatorOpacity((opacityPercent - 1) / 100f) },
                    onIncrement = { EdgeButtonStore.updateIndicatorOpacity((opacityPercent + 1) / 100f) },
                    decrementEnabled = opacityPercent > 5,
                    incrementEnabled = opacityPercent < 100
                )
            }
        }
    }
}

@Composable
private fun EdgeButtonCard(
    button: EdgeButtonConfig,
    onUpdate: ((EdgeButtonConfig) -> EdgeButtonConfig) -> Unit
) {
    val positionPercent = (button.positionPercent * 100).roundToInt()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = button.label,
                    style = MaterialTheme.typography.titleMedium
                )
                Switch(
                    checked = button.enabled,
                    onCheckedChange = { checked ->
                        onUpdate { it.copy(enabled = checked) }
                    }
                )
            }

            if (button.action == ButtonAction.POWER_DIALOG || button.action == ButtonAction.LOCK_SCREEN) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = button.action == ButtonAction.POWER_DIALOG,
                        onClick = { onUpdate { it.copy(action = ButtonAction.POWER_DIALOG) } },
                        label = { Text(text = "power menu") }
                    )
                    FilterChip(
                        selected = button.action == ButtonAction.LOCK_SCREEN,
                        onClick = { onUpdate { it.copy(action = ButtonAction.LOCK_SCREEN) } },
                        label = { Text(text = "lock screen") }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = button.edge == EdgeSide.LEFT,
                    onClick = { onUpdate { it.copy(edge = EdgeSide.LEFT) } },
                    label = { Text(text = "left") }
                )
                FilterChip(
                    selected = button.edge == EdgeSide.RIGHT,
                    onClick = { onUpdate { it.copy(edge = EdgeSide.RIGHT) } },
                    label = { Text(text = "right") }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "position: $positionPercent%",
                style = MaterialTheme.typography.bodyMedium
            )
            PrecisionSlider(
                value = button.positionPercent,
                onValueChange = { value ->
                    onUpdate { it.copy(positionPercent = value) }
                },
                valueRange = 0.05f..0.95f,
                onDecrement = {
                    onUpdate { it.copy(positionPercent = (positionPercent - 1) / 100f) }
                },
                onIncrement = {
                    onUpdate { it.copy(positionPercent = (positionPercent + 1) / 100f) }
                },
                decrementEnabled = positionPercent > 5,
                incrementEnabled = positionPercent < 95
            )

            Text(
                text = "height: ${button.heightDp} dp",
                style = MaterialTheme.typography.bodyMedium
            )
            PrecisionSlider(
                value = button.heightDp.toFloat(),
                onValueChange = { value ->
                    onUpdate { it.copy(heightDp = value.roundToInt()) }
                },
                valueRange = 28f..120f,
                onDecrement = {
                    onUpdate { it.copy(heightDp = button.heightDp - 1) }
                },
                onIncrement = {
                    onUpdate { it.copy(heightDp = button.heightDp + 1) }
                },
                decrementEnabled = button.heightDp > 28,
                incrementEnabled = button.heightDp < 120
            )
        }
    }
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
    val enabledServices = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
    return enabledServices.any {
        val info = it.resolveInfo.serviceInfo
        info.packageName == context.packageName && info.name == EdgeButtonService::class.java.name
    }
}
