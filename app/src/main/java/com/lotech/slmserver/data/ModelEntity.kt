package com.lotech.slmserver.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val addedAt: Long = System.currentTimeMillis(),
    val description: String? = null
)
