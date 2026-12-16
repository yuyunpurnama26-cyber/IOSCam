package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.MediaType

@Entity(tableName = "media_entries")
data class MediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: MediaType,
    val stillPath: String?,
    val videoPath: String?,
    val thumbnailPath: String,
    val lutName: String,
    val width: Int,
    val height: Int,
    val durationMs: Long = 0L,
    val isStabilized: Boolean = false,
    val isHdr: Boolean = true,
    val aspectLabel: String = "4:3",
    val iso: Int? = null,
    val shutterLabel: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
