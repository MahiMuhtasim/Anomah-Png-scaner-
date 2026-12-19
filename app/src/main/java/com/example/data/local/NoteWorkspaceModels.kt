package com.example.data.local

import java.io.File
import java.util.UUID

enum class NoteOutputKind {
    PDF_EXPORT,
    TXT_EXPORT,
    IMAGE_DOWNLOAD,
    AI_SUMMARY,
    AI_TRANSLATION,
    AI_PROOFREAD;

    companion object {
        fun fromStored(value: String?): NoteOutputKind =
            entries.firstOrNull { it.name == value } ?: TXT_EXPORT
    }
}

data class NoteOutputItem(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(12),
    val kind: NoteOutputKind,
    val label: String,
    val filePath: String? = null,
    val textContent: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Pure-Kotlin codec for persisting ordered source page paths and generated outputs
 * inside Room string columns without external JSON dependency or API-level issues.
 */
object NoteWorkspaceCodec {
    private const val RECORD_SEP = '\n'
    private const val FIELD_SEP = '|'

    private fun escapeField(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '%' -> sb.append("%25")
                '|' -> sb.append("%7C")
                '\n' -> sb.append("%0A")
                '\r' -> sb.append("%0D")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeField(encoded: String): String {
        val sb = StringBuilder(encoded.length)
        var i = 0
        while (i < encoded.length) {
            if (encoded[i] == '%' && i + 2 < encoded.length) {
                when (encoded.substring(i, i + 3).uppercase()) {
                    "%25" -> {
                        sb.append('%'); i += 3; continue
                    }
                    "%7C" -> {
                        sb.append('|'); i += 3; continue
                    }
                    "%0A" -> {
                        sb.append('\n'); i += 3; continue
                    }
                    "%0D" -> {
                        sb.append('\r'); i += 3; continue
                    }
                }
            }
            sb.append(encoded[i])
            i++
        }
        return sb.toString()
    }

    fun parseSourcePaths(sourcePathsData: String, fallbackImagePath: String? = null): List<String> {
        val parsed = sourcePathsData
            .split(RECORD_SEP)
            .map { unescapeField(it).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return if (parsed.isNotEmpty()) {
            parsed
        } else {
            listOfNotNull(fallbackImagePath?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

    fun encodeSourcePaths(paths: List<String>): String =
        paths.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(RECORD_SEP.toString()) { escapeField(it) }

    fun appendSourcePaths(
        existingData: String,
        fallbackImagePath: String?,
        newPaths: List<String>
    ): String {
        val existing = parseSourcePaths(existingData, fallbackImagePath)
        val merged = (existing + newPaths.map { it.trim() }.filter { it.isNotEmpty() }).distinct()
        return encodeSourcePaths(merged)
    }

    fun parseOutputs(outputsData: String): List<NoteOutputItem> {
        if (outputsData.isBlank()) return emptyList()
        return outputsData
            .split(RECORD_SEP)
            .mapNotNull { row ->
                if (row.isBlank()) return@mapNotNull null
                val parts = row.split(FIELD_SEP)
                if (parts.size < 6) return@mapNotNull null
                val id = unescapeField(parts[0]).trim()
                if (id.isEmpty()) return@mapNotNull null
                val kind = NoteOutputKind.fromStored(unescapeField(parts[1]).trim())
                val createdAt = parts[2].toLongOrNull() ?: System.currentTimeMillis()
                val label = unescapeField(parts[3])
                val filePath = unescapeField(parts[4]).takeIf { it.isNotBlank() }
                val textContent = unescapeField(parts[5]).takeIf { it.isNotBlank() }
                NoteOutputItem(
                    id = id,
                    kind = kind,
                    label = label,
                    filePath = filePath,
                    textContent = textContent,
                    createdAt = createdAt
                )
            }
    }

    fun encodeOutputs(items: List<NoteOutputItem>): String =
        items.joinToString(RECORD_SEP.toString()) { item ->
            listOf(
                escapeField(item.id),
                escapeField(item.kind.name),
                item.createdAt.toString(),
                escapeField(item.label),
                escapeField(item.filePath.orEmpty()),
                escapeField(item.textContent.orEmpty())
            ).joinToString(FIELD_SEP.toString())
        }

    fun prependOutput(
        existing: List<NoteOutputItem>,
        item: NoteOutputItem,
        maxItems: Int = 30
    ): List<NoteOutputItem> {
        val filtered = existing.filterNot { existingItem ->
            existingItem.id == item.id ||
                (!item.filePath.isNullOrBlank() && existingItem.filePath == item.filePath)
        }
        return (listOf(item) + filtered).take(maxItems)
    }

    fun deleteOutputFile(item: NoteOutputItem) {
        val path = item.filePath ?: return
        runCatching {
            val f = File(path)
            if (f.exists()) f.delete()
        }
    }

    fun deleteAllOutputFiles(outputsData: String) {
        parseOutputs(outputsData).forEach { deleteOutputFile(it) }
    }

    /**
     * Deletes local source page photos belonging strictly inside `<filesDir>/scans/`
     * so deleted notes never leak orphan scan images while external paths remain untouched.
     */
    fun deleteAllSourceFiles(
        filesDir: File,
        sourcePathsData: String,
        fallbackImagePath: String? = null
    ) {
        val allowedRoot = runCatching {
            File(filesDir, "scans").canonicalPath + File.separator
        }.getOrNull() ?: return
        parseSourcePaths(sourcePathsData, fallbackImagePath).forEach { path ->
            runCatching {
                val f = File(path)
                val canonical = f.canonicalPath
                if (canonical.startsWith(allowedRoot) && f.exists()) {
                    f.delete()
                }
            }
        }
    }
}

