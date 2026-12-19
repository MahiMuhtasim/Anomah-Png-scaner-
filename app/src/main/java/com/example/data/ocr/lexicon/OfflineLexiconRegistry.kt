package com.example.data.ocr.lexicon

/**
 * Central aggregator & duplicate-auditor for all offline OCR keyword lexicons and symbols.
 *
 * Adding future keyword batches is simple: append entries to the matching category lexicon file,
 * and `OfflineLexiconRegistry.audit()` (verified by unit tests) guarantees ZERO duplicates and
 * ZERO identity mappings across the entire combined dictionary.
 */
internal object OfflineLexiconRegistry {

    data class LexiconAudit(
        val uniqueBengaliCount: Int,
        val uniqueEnglishCount: Int,
        val symbolRuleCount: Int,
        val duplicateBengaliKeys: List<String>,
        val duplicateEnglishKeys: List<String>,
        val identityBengaliKeys: List<String>,
        val identityEnglishKeys: List<String>
    ) {
        val totalUniqueEntries: Int
            get() = uniqueBengaliCount + uniqueEnglishCount + symbolRuleCount
    }

    fun combinedBengaliEntries(baseEntries: List<Pair<String, String>>): List<Pair<String, String>> =
        buildList(baseEntries.size + 1200) {
            addAll(baseEntries)
            addAll(BengaliCoreLexicon.ENTRIES)
            addAll(BengaliCivicsHistoryLexicon.ENTRIES)
            addAll(BengaliScienceMathIctLexicon.ENTRIES)
            addAll(BengaliEnglishSymbolsLexicon.BENGALI_ENTRIES)
        }

    fun combinedEnglishEntries(): List<Pair<String, String>> =
        BengaliEnglishSymbolsLexicon.ENGLISH_ENTRIES

    fun buildNormalizedBengaliMap(
        baseEntries: List<Pair<String, String>>,
        normalizeForm: (String) -> String
    ): Map<String, String> {
        val map = HashMap<String, String>(1600)
        for ((rawKey, rawVal) in combinedBengaliEntries(baseEntries)) {
            val k = normalizeForm(rawKey)
            val v = normalizeForm(rawVal)
            if (k.isNotEmpty() && k != v && !map.containsKey(k)) {
                map[k] = v
            }
        }
        return map
    }

    fun buildEnglishMap(): Map<String, String> {
        val map = HashMap<String, String>(256)
        for ((k, v) in combinedEnglishEntries()) {
            if (k.isNotEmpty() && k != v && !map.containsKey(k)) {
                map[k] = v
            }
        }
        return map
    }

    /**
     * Strict audit checking duplicates (after Unicode normalization) and identity mappings.
     * Used by unit tests so future keyword batches can never introduce silent duplicates.
     */
    fun audit(
        baseEntries: List<Pair<String, String>>,
        normalizeForm: (String) -> String
    ): LexiconAudit {
        val seenBn = HashSet<String>(1600)
        val dupBn = mutableListOf<String>()
        val idBn = mutableListOf<String>()
        for ((rawKey, rawVal) in combinedBengaliEntries(baseEntries)) {
            val k = normalizeForm(rawKey)
            val v = normalizeForm(rawVal)
            if (k == v) {
                idBn.add(rawKey)
            }
            if (!seenBn.add(k)) {
                dupBn.add(rawKey)
            }
        }

        val seenEn = HashSet<String>(256)
        val dupEn = mutableListOf<String>()
        val idEn = mutableListOf<String>()
        for ((k, v) in combinedEnglishEntries()) {
            if (k == v) {
                idEn.add(k)
            }
            if (!seenEn.add(k)) {
                dupEn.add(k)
            }
        }

        return LexiconAudit(
            uniqueBengaliCount = seenBn.size,
            uniqueEnglishCount = seenEn.size,
            symbolRuleCount = OfflineSymbolNormalizer.SYMBOL_RULE_COUNT,
            duplicateBengaliKeys = dupBn,
            duplicateEnglishKeys = dupEn,
            identityBengaliKeys = idBn,
            identityEnglishKeys = idEn
        )
    }
}
