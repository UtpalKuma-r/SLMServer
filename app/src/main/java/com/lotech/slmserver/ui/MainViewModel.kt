package com.lotech.slmserver.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lotech.slmserver.ISlmServer
import com.lotech.slmserver.data.ModelEntity
import com.lotech.slmserver.data.ModelRepository
import com.lotech.slmserver.jni.LlamaManager
import com.lotech.slmserver.service.SlmService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ModelRepository(application)

    // Room Database Model List
    val allModels: StateFlow<List<ModelEntity>> = repository.allModels
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // JNI LlamaManager flows
    val activeModel: StateFlow<ModelEntity?> = LlamaManager.activeModel
    val defaultModelId: StateFlow<Int> = LlamaManager.defaultModelId
    val isLoaded: StateFlow<Boolean> = LlamaManager.isLoaded
    val isGenerating: StateFlow<Boolean> = LlamaManager.isGenerating
    val ramUsageMb: StateFlow<Long> = LlamaManager.ramUsageMb
    val totalSystemRamMb: StateFlow<Long> = LlamaManager.totalSystemRamMb
    val freeSystemRamMb: StateFlow<Long> = LlamaManager.freeSystemRamMb
    val otherAppsRamMb: StateFlow<Long> = LlamaManager.otherAppsRamMb
    val deviceTemperatureC: StateFlow<Float> = LlamaManager.deviceTemperatureC
    val batteryPercentage: StateFlow<Int> = LlamaManager.batteryPercentage
    val thermalStatusString: StateFlow<String> = LlamaManager.thermalStatusString
    val activeBackendInfo: StateFlow<String> = LlamaManager.activeBackendInfo
    val serverStatus: StateFlow<String> = LlamaManager.serverStatus

    // Chat playground messages
    val messages = mutableStateListOf<ChatMessage>()

    // Service Connection status
    private val _isServiceBound = MutableStateFlow(false)
    val isServiceBound: StateFlow<Boolean> = _isServiceBound.asStateFlow()

    private var slmServerAidl: ISlmServer? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            slmServerAidl = ISlmServer.Stub.asInterface(service)
            _isServiceBound.value = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            slmServerAidl = null
            _isServiceBound.value = false
        }
    }

    init {
        LlamaManager.setApplicationContext(application)
        // Start the service and bind to it when the ViewModel is initialized
        startServerService()
        bindServerService()

        // Put a welcome message
        messages.add(
            ChatMessage(
                sender = "Server",
                text = "Welcome to the SLM Chat Playground! Load a GGUF model and start chatting locally."
            )
        )
    }

    fun startServerService() {
        val context = getApplication<Application>()
        val intent = Intent(context, SlmService::class.java).apply {
            action = SlmService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopServerService() {
        val context = getApplication<Application>()
        val intent = Intent(context, SlmService::class.java).apply {
            action = SlmService.ACTION_STOP
        }
        context.startService(intent)
    }

    fun bindServerService() {
        if (!_isServiceBound.value) {
            val context = getApplication<Application>()
            val intent = Intent(context, SlmService::class.java)
            context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }

    fun unbindServerService() {
        if (_isServiceBound.value) {
            val context = getApplication<Application>()
            context.unbindService(serviceConnection)
            _isServiceBound.value = false
            slmServerAidl = null
        }
    }

    fun setDefaultModel(model: ModelEntity) {
        LlamaManager.setDefaultModelId(model.id)
    }

    fun loadModel(model: ModelEntity) {
        viewModelScope.launch {
            LlamaManager.loadModel(model)
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            LlamaManager.unloadModel()
        }
    }

    fun sendMessage(prompt: String) {
        if (prompt.isBlank()) return

        messages.add(ChatMessage(sender = "User", text = prompt))

        viewModelScope.launch {
            val serverMsgIndex = messages.size
            messages.add(ChatMessage(sender = "Server", text = ""))

            // Start collecting streaming text for UI responsiveness
            val streamJob = launch {
                LlamaManager.streamingText.collect { streamingText ->
                    if (serverMsgIndex < messages.size) {
                        messages[serverMsgIndex] = messages[serverMsgIndex].copy(text = streamingText)
                    }
                }
            }

            withContext(Dispatchers.IO) {
                // Call the service AIDL interface synchronously
                val response = try {
                    slmServerAidl?.generateResponse(prompt) 
                        ?: "Error: Server service is not bound. Please start the service."
                } catch (e: Exception) {
                    "Error during AIDL execution: ${e.localizedMessage}"
                }

                withContext(Dispatchers.Main) {
                    streamJob.cancel()
                    if (serverMsgIndex < messages.size) {
                        messages[serverMsgIndex] = messages[serverMsgIndex].copy(text = response)
                    }
                }
            }
        }
    }

    fun importModel(uri: Uri, displayName: String) {
        viewModelScope.launch {
            val imported = repository.importModel(uri, displayName)
            if (imported != null && defaultModelId.value == -1) {
                LlamaManager.setDefaultModelId(imported.id)
            }
        }
    }

    fun deleteModel(model: ModelEntity) {
        viewModelScope.launch {
            // If deleting the active model, unload it first
            if (activeModel.value?.id == model.id) {
                unloadModel()
            }
            if (defaultModelId.value == model.id) {
                LlamaManager.setDefaultModelId(-1)
            }
            repository.deleteModel(model)
        }
    }

    fun clearChat() {
        messages.clear()
        messages.add(
            ChatMessage(
                sender = "Server",
                text = "Chat cleared. Ready for new inputs."
            )
        )
    }

    override fun onCleared() {
        super.onCleared()
        unbindServerService()
    }
}
