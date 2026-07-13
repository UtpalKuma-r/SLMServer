package com.lotech.slmserver.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY addedAt DESC")
    fun getAllModels(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models ORDER BY addedAt DESC")
    suspend fun getAllModelsList(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE id = :id LIMIT 1")
    suspend fun getModelById(id: Int): ModelEntity?

    @Query("SELECT * FROM models WHERE name = :name OR name || '.gguf' = :name OR :name = name || '.bin' LIMIT 1")
    suspend fun getModelByName(name: String): ModelEntity?

    @Query("SELECT * FROM models WHERE path = :path LIMIT 1")
    suspend fun getModelByPath(path: String): ModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertModel(model: ModelEntity): Long

    @Delete
    suspend fun deleteModel(model: ModelEntity)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun deleteModelById(id: Int)
}
