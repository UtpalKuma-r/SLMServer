package com.lotech.slmserver.jni

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import com.lotech.slmserver.data.ModelEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.RandomAccessFile
import java.text.DecimalFormat

object LlamaManager {
    private val mutex = Mutex()
    private var nativeContextPtr: Long = 0

    private val _activeModel = MutableStateFlow<ModelEntity?>(null)
    val activeModel: StateFlow<ModelEntity?> = _activeModel.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _serverStatus = MutableStateFlow("Stopped")
    val serverStatus: StateFlow<String> = _serverServerStatus()

    private fun _serverServerStatus(): StateFlow<String> {
        return _serverStatus
    }

    private var appContext: Context? = null

    private val _defaultModelId = MutableStateFlow<Int>(-1)
    val defaultModelId: StateFlow<Int> = _defaultModelId.asStateFlow()

    fun setApplicationContext(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences("slm_prefs", Context.MODE_PRIVATE)
        _defaultModelId.value = prefs.getInt("default_model_id", -1)
    }

    fun setDefaultModelId(id: Int) {
        _defaultModelId.value = id
        appContext?.getSharedPreferences("slm_prefs", Context.MODE_PRIVATE)?.edit()?.putInt("default_model_id", id)?.apply()
    }

    private val _ramUsageMb = MutableStateFlow(0L)
    val ramUsageMb: StateFlow<Long> = _ramUsageMb.asStateFlow()

    private val _totalSystemRamMb = MutableStateFlow(8192L)
    val totalSystemRamMb: StateFlow<Long> = _totalSystemRamMb.asStateFlow()

    private val _freeSystemRamMb = MutableStateFlow(4096L)
    val freeSystemRamMb: StateFlow<Long> = _freeSystemRamMb.asStateFlow()

    private val _otherAppsRamMb = MutableStateFlow(4096L)
    val otherAppsRamMb: StateFlow<Long> = _otherAppsRamMb.asStateFlow()

    private val _deviceTemperatureC = MutableStateFlow(32.5f)
    val deviceTemperatureC: StateFlow<Float> = _deviceTemperatureC.asStateFlow()

    private val _batteryPercentage = MutableStateFlow(100)
    val batteryPercentage: StateFlow<Int> = _batteryPercentage.asStateFlow()

    private val _thermalStatusString = MutableStateFlow("Normal")
    val thermalStatusString: StateFlow<String> = _thermalStatusString.asStateFlow()

    private val _activeBackendInfo = MutableStateFlow("CPU Only (Idle)")
    val activeBackendInfo: StateFlow<String> = _activeBackendInfo.asStateFlow()

    private val _isAcceptingRequests = MutableStateFlow(true)
    val isAcceptingRequests: StateFlow<Boolean> = _isAcceptingRequests.asStateFlow()

    fun setAcceptingRequests(accepting: Boolean) {
        _isAcceptingRequests.value = accepting
    }

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private var statsJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    init {
        startStatsMonitoring()
    }

    fun setServerStatus(status: String) {
        _serverStatus.value = status
    }

    suspend fun loadModel(model: ModelEntity): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (_isLoaded.value) {
                unloadModelInternal()
            }

            _serverStatus.value = "Loading..."
            try {
                val ptr = LlamaBridge.initContext(model.path)
                if (ptr != 0L) {
                    nativeContextPtr = ptr
                    _activeModel.value = model
                    _isLoaded.value = true
                    _serverStatus.value = "Idle (Model Loaded)"
                    _activeBackendInfo.value = LlamaBridge.getBackendInfo()
                    _isAcceptingRequests.value = true
                    if (_defaultModelId.value == -1) {
                        setDefaultModelId(model.id)
                    }
                    return@withContext true
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            _serverStatus.value = "Stopped (Load Failed)"
            _activeBackendInfo.value = "CPU Only (Idle)"
            return@withContext false
        }
    }

    suspend fun unloadModel() = mutex.withLock {
        withContext(Dispatchers.IO) {
            unloadModelInternal()
            _serverStatus.value = "Stopped"
            _activeBackendInfo.value = "CPU Only (Idle)"
        }
    }

    private fun unloadModelInternal() {
        if (_isLoaded.value && nativeContextPtr != 0L) {
            try {
                LlamaBridge.freeContext(nativeContextPtr)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            nativeContextPtr = 0
            _activeModel.value = null
            _isLoaded.value = false
            _activeBackendInfo.value = "CPU Only (Idle)"
        }
        _isAcceptingRequests.value = true
    }

    suspend fun generateText(prompt: String, callback: TokenCallback?): String = withContext(Dispatchers.IO) {
        if (!_isAcceptingRequests.value) {
            return@withContext "Error: Server has stopped accepting requests (Hit KILL in notification to shutdown)."
        }
        if (!_isLoaded.value || nativeContextPtr == 0L) {
            return@withContext "Error: No model loaded in server."
        }

        _isGenerating.value = true
        _streamingText.value = ""
        _serverStatus.value = "Generating..."
        try {
            val response = LlamaBridge.generate(nativeContextPtr, prompt, object : TokenCallback {
                override fun onToken(token: String) {
                    _streamingText.value += token
                    callback?.onToken(token)
                }
            })
            _serverStatus.value = "Idle (Model Loaded)"
            _isGenerating.value = false
            return@withContext response
        } catch (e: Exception) {
            _serverStatus.value = "Idle (Model Loaded)"
            _isGenerating.value = false
            return@withContext "Error during JNI generation: ${e.localizedMessage}"
        }
    }

    private fun startStatsMonitoring() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (true) {
                updateMemoryStats()
                updateHardwareStats()
                try {
                    if (_isLoaded.value) {
                        _activeBackendInfo.value = LlamaBridge.getBackendInfo()
                    } else {
                        _activeBackendInfo.value = "CPU Only (Idle)"
                    }
                } catch (e: Exception) {
                    // Ignore if bridge not ready
                }
                delay(1000)
            }
        }
    }

    private fun updateMemoryStats() {
        try {
            val memInfo = Debug.MemoryInfo()
            Debug.getMemoryInfo(memInfo)
            
            val privateDirtyMb = memInfo.totalPrivateDirty / 1024L
            val nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
            val javaHeapMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L)
            
            val slmServerUsedMb = if (privateDirtyMb > (nativeHeapMb + javaHeapMb)) privateDirtyMb else (nativeHeapMb + javaHeapMb)
            _ramUsageMb.value = slmServerUsedMb.coerceAtLeast(15L)

            val context = appContext
            if (context != null) {
                val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val sysMemInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(sysMemInfo)

                val totalSysMb = sysMemInfo.totalMem / (1024L * 1024L)
                val freeSysMb = sysMemInfo.availMem / (1024L * 1024L)
                val totalUsedSysMb = (totalSysMb - freeSysMb).coerceAtLeast(0L)
                val otherAppsUsedMb = (totalUsedSysMb - _ramUsageMb.value).coerceAtLeast(0L)

                _totalSystemRamMb.value = totalSysMb
                _freeSystemRamMb.value = freeSysMb
                _otherAppsRamMb.value = otherAppsUsedMb
            } else {
                val total = _totalSystemRamMb.value
                val free = _freeSystemRamMb.value
                _otherAppsRamMb.value = (total - free - _ramUsageMb.value).coerceAtLeast(0L)
            }
        } catch (e: Exception) {
            if (_ramUsageMb.value == 0L) _ramUsageMb.value = 150L
        }
    }

    private fun updateHardwareStats() {
        val context = appContext ?: return
        try {
            val batteryIntent = context.registerReceiver(
                null,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
            )
            if (batteryIntent != null) {
                val level = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                val scale = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
                if (level != -1 && scale != -1) {
                    val pct = ((level.toFloat() / scale.toFloat()) * 100f).toInt()
                    _batteryPercentage.value = pct
                }

                val tempTenths = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1)
                if (tempTenths != -1) {
                    _deviceTemperatureC.value = tempTenths / 10f
                }
            }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                val thermalStatus = powerManager.currentThermalStatus
                _thermalStatusString.value = when (thermalStatus) {
                    android.os.PowerManager.THERMAL_STATUS_NONE -> "Normal"
                    android.os.PowerManager.THERMAL_STATUS_LIGHT -> "Warm (Light)"
                    android.os.PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Throttling"
                    android.os.PowerManager.THERMAL_STATUS_SEVERE -> "Hot (Severe)"
                    android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "Critical Throttling"
                    android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                    android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "Overheating Shutdown"
                    else -> "Normal"
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
