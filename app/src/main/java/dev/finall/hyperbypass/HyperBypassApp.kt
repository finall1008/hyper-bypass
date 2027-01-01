package dev.finall.hyperbypass

import android.app.Application
import android.content.Context
import dev.finall.hyperbypass.data.BypassPreferences
import dev.finall.hyperbypass.notify.IslandNotificationManager
import dev.finall.hyperbypass.power.McaBypassController
import dev.finall.hyperbypass.power.PowerTelemetry
import dev.finall.hyperbypass.root.RootShell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RuntimeSnapshot(
    val serviceRunning: Boolean = false,
    val bypassActive: Boolean = false,
    val activeTriggerPackage: String? = null,
    val activeTriggerLabel: String = "",
    val foregroundPackage: String? = null,
    val telemetry: PowerTelemetry = PowerTelemetry(),
    val lastEventMessage: String = "",
    val bypassUnhealthy: Boolean = false,
    val lastReason: String = ""
)

class HyperBypassApp : Application() {

    lateinit var preferences: BypassPreferences
        private set
    lateinit var rootShell: RootShell
        private set
    lateinit var controller: McaBypassController
        private set
    lateinit var islandManager: IslandNotificationManager
        private set

    private val _runtimeFlow = MutableStateFlow(RuntimeSnapshot())
    val runtimeFlow: StateFlow<RuntimeSnapshot> = _runtimeFlow.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        preferences = BypassPreferences(this)
        rootShell = RootShell()
        controller = McaBypassController(rootShell)
        islandManager = IslandNotificationManager(this)
        islandManager.ensureChannels()
    }

    fun updateRuntime(transform: (RuntimeSnapshot) -> RuntimeSnapshot) {
        _runtimeFlow.value = transform(_runtimeFlow.value)
    }

    companion object {
        fun from(context: Context): HyperBypassApp =
            context.applicationContext as HyperBypassApp
    }
}
