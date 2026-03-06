package io.owyr7.pokescanner.domain.analysis

import android.content.Context
import org.json.JSONArray
import java.text.Normalizer
import kotlin.math.abs

object PokemonNameResolver {
    @Volatile
    private var aliasToEnglish: Map<String, String>? = null

    fun resolveMany(context: Context, rawNames: List<String>): List<String> {
        ensureLoaded(context)
        return rawNames
            .asSequence()
            .mapNotNull { resolveOne(context, it) }
            .distinct()
            .toList()
    }

    fun resolveOne(context: Context, rawName: String): String? {
        ensureLoaded(context)
        val normalized = normalize(rawName)
        if (normalized.isBlank()) return null

        val aliases = aliasToEnglish.orEmpty()
        aliases[normalized]?.let { return it }

        return findFuzzy(normalized, aliases)
    }

    private fun ensureLoaded(context: Context) {
        if (aliasToEnglish != null) return

        synchronized(this) {
            if (aliasToEnglish != null) return

            val files = listOf(
                "pokemon_names/en.json",
                "pokemon_names/de.json",
                "pokemon_names/es.json",
                "pokemon_names/fr.json",
                "pokemon_names/ja.json",
                "pokemon_names/ko.json",
                "pokemon_names/ru.json",
                "pokemon_names/th.json",
                "pokemon_names/zh-hans.json",
                "pokemon_names/zh-hant.json"
            )

            val namesByLanguage = files.mapNotNull { file ->
                runCatching { file to loadArray(context, file) }.getOrNull()
            }.toMap()

            val english = namesByLanguage["pokemon_names/en.json"].orEmpty()
            val map = linkedMapOf<String, String>()

            english.forEachIndexed { index, englishName ->
                if (englishName.isBlank()) return@forEachIndexed
                val normalizedEnglish = normalize(englishName)
                if (normalizedEnglish.isNotBlank()) {
                    map[normalizedEnglish] = englishName
                }

                namesByLanguage.values.forEach { languageNames ->
                    val alias = languageNames.getOrNull(index).orEmpty()
                    if (alias.isBlank()) return@forEach
                    val normalizedAlias = normalize(alias)
                    if (normalizedAlias.isNotBlank()) {
                        map[normalizedAlias] = englishName
                    }
                }
            }

            aliasToEnglish = map
        }
    }

    private fun loadArray(context: Context, assetPath: String): List<String> {
        val raw = context.assets.open(assetPath).bufferedReader().use { it.readText() }
        val json = JSONArray(raw)
        return buildList(json.length()) {
            for (index in 0 until json.length()) {
                add(json.optString(index).orEmpty())
            }
        }
    }

    private fun findFuzzy(
        normalized: String,
        aliases: Map<String, String>
    ): String? {
        var bestDistance = Int.MAX_VALUE
        var bestEnglish: String? = null

        aliases.forEach { (alias, english) ->
            if (abs(alias.length - normalized.length) > 2) return@forEach

            val distance = levenshteinBounded(normalized, alias, 2)
            if (distance < bestDistance) {
                bestDistance = distance
                bestEnglish = english
            }
        }

        return when {
            bestDistance <= 1 -> bestEnglish
            normalized.length >= 6 && bestDistance <= 2 -> bestEnglish
            else -> null
        }
    }

    private fun levenshteinBounded(left: String, right: String, maxDistance: Int): Int {
        if (left == right) return 0
        if (left.isEmpty()) return right.length
        if (right.isEmpty()) return left.length
        if (abs(left.length - right.length) > maxDistance) return maxDistance + 1

        val previous = IntArray(right.length + 1) { it }
        val current = IntArray(right.length + 1)

        for (i in left.indices) {
            current[0] = i + 1
            var rowMin = current[0]

            for (j in right.indices) {
                val cost = if (left[i] == right[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
                if (current[j + 1] < rowMin) rowMin = current[j + 1]
            }

            if (rowMin > maxDistance) return maxDistance + 1

            for (k in previous.indices) {
                previous[k] = current[k]
            }
        }

        return previous[right.length]
    }

    private fun normalize(value: String): String {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s'-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}


