package com.lotech.slmserver.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Process
import androidx.core.app.NotificationCompat
import com.lotech.slmserver.ISlmServer
import com.lotech.slmserver.MainActivity
import com.lotech.slmserver.data.ModelRepository
import com.lotech.slmserver.jni.LlamaBridge
import com.lotech.slmserver.jni.LlamaManager
import com.lotech.slmserver.jni.TokenCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class SlmService : Service() {

    companion object {
        const val CHANNEL_ID = "com.lotech.slmserver.service.CHANNEL"
        const val NOTIFICATION_ID = 1001

        const val ACTION_STOP = "com.lotech.slmserver.ACTION_STOP"
        const val ACTION_KILL = "com.lotech.slmserver.ACTION_KILL"
        const val ACTION_START = "com.lotech.slmserver.ACTION_START"

        // Idle unload timeout: 5 minutes (300 seconds)
        const val IDLE_TIMEOUT_MS = 5 * 60 * 1000L
    }

    private val scope = CoroutineScope(Dispatchers.Default)
    private var idleJob: Job? = null

    private val binder = object : ISlmServer.Stub() {
        override fun generateResponse(prompt: String?): String {
            if (!LlamaManager.isAcceptingRequests.value) {
                return "Error: Server has stopped accepting requests (Hit KILL in notification to shutdown)."
            }
            resetIdleTimer()
            val promptText = prompt ?: ""
            
            return runBlocking {
                if (!LlamaManager.isLoaded.value) {
                    val repo = ModelRepository(this@SlmService)
                    val defaultId = LlamaManager.defaultModelId.value
                    val modelToLoad = if (defaultId != -1) repo.getModelById(defaultId) else repo.getAllModelsList().firstOrNull()
                    if (modelToLoad != null) {
                        LlamaManager.loadModel(modelToLoad)
                    }
                }
                LlamaManager.generateText(promptText, object : TokenCallback {
                    override fun onToken(token: String) {
                        resetIdleTimer()
                    }
                })
            }
        }

        override fun listAvailableModels(): List<String> = runBlocking {
            val repo = ModelRepository(this@SlmService)
            repo.getAllModelsList().map { "${it.name}.gguf" }
        }

        override fun getDefaultModel(): String = runBlocking {
            val repo = ModelRepository(this@SlmService)
            val defaultId = LlamaManager.defaultModelId.value
            val defaultModel = if (defaultId != -1) repo.getModelById(defaultId) else repo.getAllModelsList().firstOrNull()
            defaultModel?.let { "${it.name}.gguf" } ?: "No default model set"
        }

        override fun loadModel(modelName: String?): Boolean = runBlocking {
            if (modelName.isNullOrBlank()) return@runBlocking false
            val repo = ModelRepository(this@SlmService)
            val cleanName = modelName.removeSuffix(".gguf").removeSuffix(".bin")
            val targetModel = repo.getModelByName(cleanName) ?: repo.getAllModelsList().find { it.name.equals(cleanName, ignoreCase = true) || it.path.endsWith(modelName, ignoreCase = true) }
            if (targetModel != null) {
                LlamaManager.loadModel(targetModel)
            } else {
                false
            }
        }

        override fun generateResponseWithModel(prompt: String?, modelName: String?): String {
            if (!LlamaManager.isAcceptingRequests.value) {
                return "Error: Server has stopped accepting requests (Hit KILL in notification to shutdown)."
            }
            resetIdleTimer()
            val promptText = prompt ?: ""
            return runBlocking {
                if (!modelName.isNullOrBlank()) {
                    val active = LlamaManager.activeModel.value
                    val cleanName = modelName.removeSuffix(".gguf").removeSuffix(".bin")
                    if (active == null || !active.name.equals(cleanName, ignoreCase = true)) {
                        val success = loadModel(modelName)
                        if (!success) {
                            return@runBlocking "Error: Could not find or load model '$modelName'."
                        }
                    }
                } else if (!LlamaManager.isLoaded.value) {
                    val repo = ModelRepository(this@SlmService)
                    val defaultId = LlamaManager.defaultModelId.value
                    val modelToLoad = if (defaultId != -1) repo.getModelById(defaultId) else repo.getAllModelsList().firstOrNull()
                    if (modelToLoad != null) {
                        LlamaManager.loadModel(modelToLoad)
                    }
                }
                LlamaManager.generateText(promptText, object : TokenCallback {
                    override fun onToken(token: String) {
                        resetIdleTimer()
                    }
                })
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        LlamaManager.setApplicationContext(this)
        createNotificationChannel()
        startForegroundWithNotification()

        // Observe LlamaManager state changes and update the notification reactively
        scope.launch {
            combine(
                LlamaManager.activeModel,
                LlamaManager.serverStatus,
                LlamaManager.activeBackendInfo,
                LlamaManager.isAcceptingRequests
            ) { model, status, _, isAccepting ->
                buildNotification(model?.name, status, isAccepting)
            }.collect { notification ->
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, notification)
            }
        }

        resetIdleTimer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // Stop accepting new requests and change button to KILL
                scope.launch {
                    LlamaManager.setAcceptingRequests(false)
                    LlamaManager.setServerStatus("Stopped accepting requests (Hit KILL to terminate)")
                }
            }
            ACTION_KILL -> {
                // Kill server right now, even if current task is incomplete, free up memory, and shut down service
                scope.launch {
                    LlamaManager.setAcceptingRequests(true)
                    LlamaManager.unloadModel()
                    stopForeground(true)
                    stopSelf()
                }
            }
            ACTION_START -> {
                LlamaManager.setAcceptingRequests(true)
                resetIdleTimer()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder {
        resetIdleTimer()
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        resetIdleTimer()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        idleJob?.cancel()
    }

    private fun resetIdleTimer() {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(IDLE_TIMEOUT_MS)
            // Model has been idle for IDLE_TIMEOUT_MS, unload it to save RAM
            if (LlamaManager.isLoaded.value) {
                LlamaManager.unloadModel()
                LlamaManager.setServerStatus("Idle (Model Unloaded due to inactivity)")
            }
        }
    }

    private fun startForegroundWithNotification() {
        val notification = buildNotification(LlamaManager.activeModel.value?.name, LlamaManager.serverStatus.value, LlamaManager.isAcceptingRequests.value)
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(modelName: String?, status: String, isAccepting: Boolean = LlamaManager.isAcceptingRequests.value): Notification {
        val actionIntent = if (isAccepting) {
            Intent(this, SlmService::class.java).apply { action = ACTION_STOP }
        } else {
            Intent(this, SlmService::class.java).apply { action = ACTION_KILL }
        }
        val actionPendingIntent = PendingIntent.getService(
            this, if (isAccepting) 0 else 1, actionIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val actionTitle = if (isAccepting) "STOP" else "KILL"
        val actionIcon = if (isAccepting) android.R.drawable.ic_media_pause else android.R.drawable.ic_delete

        val mainIntent = Intent(this, MainActivity::class.java)
        val mainPendingIntent = PendingIntent.getActivity(
            this, 2, mainIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ramMb = LlamaManager.ramUsageMb.value
        val totalRamMb = LlamaManager.totalSystemRamMb.value
        val freeRamMb = LlamaManager.freeSystemRamMb.value
        val tempC = LlamaManager.deviceTemperatureC.value
        val batteryPct = LlamaManager.batteryPercentage.value
        val backendInfo = LlamaManager.activeBackendInfo.value

        val title = if (modelName != null) "🧠 SLM Server: $modelName" else "🧠 SLM Server Idle"
        val shortSummary = "$status | $backendInfo"
        
        val bigText = """
            Status: $status
            ⚡ GPU Backend: $backendInfo
            🧠 RAM: $ramMb MB used by SLM | Free: $freeRamMb MB / $totalRamMb MB Total
            🌡️ Temp: ${String.format("%.1f", tempC)}°C | 🔋 Battery: $batteryPct%
        """.trimIndent()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(shortSummary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(mainPendingIntent)
            .addAction(actionIcon, actionTitle, actionPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SLM Server Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows SLM Server state and controls"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
