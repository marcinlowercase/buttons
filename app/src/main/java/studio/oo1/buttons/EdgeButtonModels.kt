package studio.oo1.buttons

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val MAX_EDGE_EXCLUSION_DP = 200

enum class EdgeSide {
    LEFT,
    RIGHT
}

enum class ButtonAction {
    POWER_DIALOG,
    LOCK_SCREEN,
    VOLUME_UP,
    VOLUME_DOWN
}

data class EdgeButtonConfig(
    val id: String,
    val label: String,
    val action: ButtonAction,
    val enabled: Boolean,
    val edge: EdgeSide,
    val positionPercent: Float,
    val heightDp: Int
)

data class EdgeButtonSettings(
    val widthDp: Int = DEFAULT_WIDTH_DP,
    val showIndicator: Boolean = true,
    val indicatorOpacity: Float = DEFAULT_INDICATOR_OPACITY,
    val buttons: List<EdgeButtonConfig> = defaultButtons()
) {
    fun totalHeightDp(side: EdgeSide): Int {
        return buttons
            .filter { it.enabled && it.edge == side }
            .sumOf { it.heightDp }
    }
}

private const val PREFS_NAME = "edge_buttons_prefs"
private const val KEY_WIDTH_DP = "width_dp"
private const val KEY_SHOW_INDICATOR = "show_indicator"
private const val KEY_INDICATOR_OPACITY = "indicator_opacity"

private const val DEFAULT_WIDTH_DP = 24
private const val DEFAULT_INDICATOR_OPACITY = 1.0f

private const val ID_POWER = "power"
private const val ID_VOLUME_UP = "volume_up"
private const val ID_VOLUME_DOWN = "volume_down"

private fun defaultButtons(): List<EdgeButtonConfig> = listOf(
    EdgeButtonConfig(
        id = ID_POWER,
        label = "power",
        action = ButtonAction.POWER_DIALOG,
        enabled = true,
        edge = EdgeSide.RIGHT,
        positionPercent = 0.28f,
        heightDp = 52
    ),
    EdgeButtonConfig(
        id = ID_VOLUME_UP,
        label = "volume up",
        action = ButtonAction.VOLUME_UP,
        enabled = true,
        edge = EdgeSide.RIGHT,
        positionPercent = 0.40f,
        heightDp = 52
    ),
    EdgeButtonConfig(
        id = ID_VOLUME_DOWN,
        label = "volume down",
        action = ButtonAction.VOLUME_DOWN,
        enabled = true,
        edge = EdgeSide.RIGHT,
        positionPercent = 0.48f,
        heightDp = 52
    )
)

object EdgeButtonStore {
    private var prefs: SharedPreferences? = null
    private val mutableState = MutableStateFlow(EdgeButtonSettings())
    val state: StateFlow<EdgeButtonSettings> = mutableState.asStateFlow()

    fun init(context: Context) {
        synchronized(this) {
            if (prefs != null) return
            val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs
            mutableState.value = loadFromPrefs(sharedPrefs)
        }
    }

    fun updateWidthDp(widthDp: Int) {
        val clamped = widthDp.coerceIn(16, 48)
        updateState(mutableState.value.copy(widthDp = clamped))
    }

    fun updateShowIndicator(show: Boolean) {
        updateState(mutableState.value.copy(showIndicator = show))
    }

    fun updateIndicatorOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0.05f, 1.0f)
        updateState(mutableState.value.copy(indicatorOpacity = clamped))
    }

    fun updateButton(id: String, transform: (EdgeButtonConfig) -> EdgeButtonConfig) {
        val current = mutableState.value
        val updated = current.buttons.map { button ->
            if (button.id == id) sanitizeButton(transform(button)) else button
        }
        updateState(current.copy(buttons = updated))
    }

    fun resetDefaults() {
        updateState(EdgeButtonSettings())
    }

    private fun sanitizeButton(button: EdgeButtonConfig): EdgeButtonConfig {
        return button.copy(
            positionPercent = button.positionPercent.coerceIn(0.05f, 0.95f),
            heightDp = button.heightDp.coerceIn(28, 120)
        )
    }

    private fun updateState(settings: EdgeButtonSettings) {
        mutableState.value = settings
        saveToPrefs(settings)
    }

    private fun loadFromPrefs(sharedPrefs: SharedPreferences): EdgeButtonSettings {
        val buttons = defaultButtons().map { defaultButton ->
            val prefix = "${defaultButton.id}_"
            val actionName = sharedPrefs.getString("${prefix}action", defaultButton.action.name)
            val action = ButtonAction.entries.firstOrNull { it.name == actionName } ?: defaultButton.action
            val edgeName = sharedPrefs.getString("${prefix}edge", defaultButton.edge.name)
            val edge = EdgeSide.entries.firstOrNull { it.name == edgeName } ?: defaultButton.edge
            sanitizeButton(
                defaultButton.copy(
                    action = action,
                    enabled = sharedPrefs.getBoolean("${prefix}enabled", defaultButton.enabled),
                    edge = edge,
                    positionPercent = sharedPrefs.getFloat("${prefix}position", defaultButton.positionPercent),
                    heightDp = sharedPrefs.getInt("${prefix}height", defaultButton.heightDp)
                )
            )
        }
        return EdgeButtonSettings(
            widthDp = sharedPrefs.getInt(KEY_WIDTH_DP, DEFAULT_WIDTH_DP).coerceIn(16, 48),
            showIndicator = sharedPrefs.getBoolean(KEY_SHOW_INDICATOR, true),
            indicatorOpacity = sharedPrefs.getFloat(KEY_INDICATOR_OPACITY, DEFAULT_INDICATOR_OPACITY).coerceIn(0.05f, 1.0f),
            buttons = buttons
        )
    }

    private fun saveToPrefs(settings: EdgeButtonSettings) {
        val sharedPrefs = prefs ?: return
        val editor = sharedPrefs.edit()
        editor.putInt(KEY_WIDTH_DP, settings.widthDp)
        editor.putBoolean(KEY_SHOW_INDICATOR, settings.showIndicator)
        editor.putFloat(KEY_INDICATOR_OPACITY, settings.indicatorOpacity)
        for (button in settings.buttons) {
            val prefix = "${button.id}_"
            editor.putString("${prefix}action", button.action.name)
            editor.putBoolean("${prefix}enabled", button.enabled)
            editor.putString("${prefix}edge", button.edge.name)
            editor.putFloat("${prefix}position", button.positionPercent)
            editor.putInt("${prefix}height", button.heightDp)
        }
        editor.apply()
    }
}
