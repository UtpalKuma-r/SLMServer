package com.lotech.slmserver.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ModelRepository(private val context: Context) {
    private val modelDao = AppDatabase.getDatabase(context).modelDao()

    val allModels: Flow<List<ModelEntity>> = modelDao.getAllModels()

    suspend fun getAllModelsList(): List<ModelEntity> = withContext(Dispatchers.IO) {
        modelDao.getAllModelsList()
    }

    suspend fun getModelById(id: Int): ModelEntity? = withContext(Dispatchers.IO) {
        modelDao.getModelById(id)
    }

    suspend fun getModelByName(name: String): ModelEntity? = withContext(Dispatchers.IO) {
        modelDao.getModelByName(name)
    }

    suspend fun getModelByPath(path: String): ModelEntity? = withContext(Dispatchers.IO) {
        modelDao.getModelByPath(path)
    }

    suspend fun insertModel(model: ModelEntity): Long = withContext(Dispatchers.IO) {
        modelDao.insertModel(model)
    }

    suspend fun deleteModel(model: ModelEntity) = withContext(Dispatchers.IO) {
        // Delete the actual file from storage
        try {
            val file = File(model.path)
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        modelDao.deleteModel(model)
    }

    /**
     * Copies a selected GGUF file from a Content Uri to the app's internal storage directory,
     * then saves its metadata into the database.
     */
    suspend fun importModel(uri: Uri, displayName: String): ModelEntity? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val modelsDir = File(context.filesDir, "models")
            if (!modelsDir.exists()) {
                modelsDir.mkdirs()
            }

            // Create target file name based on input
            val cleanName = displayName.replace("\\s+".toRegex(), "_")
            val targetFile = File(modelsDir, cleanName)

            // Open stream and copy contents
            resolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(targetFile).use { outputStream ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (inputStream.read(buffer).also { read = it } != -1) {
                        outputStream.write(buffer, 0, read)
                    }
                }
            }

            if (targetFile.exists()) {
                val sizeBytes = targetFile.length()
                val modelEntity = ModelEntity(
                    name = displayName.removeSuffix(".gguf"),
                    path = targetFile.absolutePath,
                    sizeBytes = sizeBytes,
                    description = "GGUF model imported locally (${formatSize(sizeBytes)})"
                )
                val id = modelDao.insertModel(modelEntity)
                return@withContext modelEntity.copy(id = id.toInt())
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext null
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
        return String.format("%.2f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
    }
}
