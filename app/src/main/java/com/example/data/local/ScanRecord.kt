package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class OcrMode {
    AI_MULTILINGUAL,
    OFFLINE_ENGLISH
}

@Entity(tableName = "scan_records")
data class ScanRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val extractedText: String,
    val mode: String,
    val imagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
