package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class OcrMode {
    OFFLINE_BENGALI_MIXED,
    OFFLINE_BENGALI,
    OFFLINE_ENGLISH;

    companion object {
        fun fromStored(value: String?): OcrMode = when (value) {
            OFFLINE_BENGALI_MIXED.name, "AI_MULTILINGUAL" -> OFFLINE_BENGALI_MIXED
            OFFLINE_BENGALI.name -> OFFLINE_BENGALI
            OFFLINE_ENGLISH.name -> OFFLINE_ENGLISH
            else -> OFFLINE_BENGALI_MIXED
        }
    }
}

@Entity(tableName = "scan_records")
data class ScanRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val extractedText: String,
    val mode: String,
    val imagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val sourcePathsData: String = "",
    val outputsData: String = ""
)
