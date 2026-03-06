package io.owyr7.pokescanner.domain.analysis

import io.owyr7.pokescanner.data.remote.CardDto
import java.text.Normalizer
import kotlin.math.max

private data class NameHpHint(
    val name: String,
    val hp: Int
)

class CardMatcher(
    ocrLines: List<String>
) {
    private val lines = ocrLines
        .map { it.trim() }
        .filter { it.isNotBlank() }

    private val normalizedLines = lines.map(::normalize)
    private val normalizedFull = normalizedLines.joinToString(" ")
    private val collectorHints = extractCollectorHints(lines)
    private val collectorTotals = extractCollectorTotals(lines)
    private val setCodeHints = extractSetCodeHints(lines)
    private val hitPointHints = extractHitPointHints(lines)
    private val nameHints = extractNameHints(lines)
    private val nameHpHints = extractNameHpHints(lines)

    fun buildQueries(): List<String> {
        val queries = linkedSetOf<String>()
        val names = nameHints.take(8)
        val hpValues = hitPointHints.take(5)

        nameHpHints.take(6).forEach { hint ->
            val safeName = sanitizeForQuery(hint.name)
            if (safeName.isNotBlank()) {
                queries += "name:\"$safeName\" hp:${hint.hp}"
            }
        }

        names.forEach { name ->
            val safeName = sanitizeForQuery(name)
            if (safeName.isBlank()) return@forEach

            hpValues.forEach { hp ->
                queries += "name:\"$safeName\" hp:$hp"
            }

            queries += "name:\"$safeName\""

            safeName.split(" ")
                .map(String::trim)
                .filter { it.length >= 3 }
                .take(3)
                .forEach { token ->
                    if (hpValues.isNotEmpty()) {
                        hpValues.take(2).forEach { hp ->
                            queries += "name:$token hp:$hp"
                        }
                    }
                    queries += "name:$token"
                }
        }

        hpValues.forEach { hp ->
            queries += "hp:$hp"
        }

        normalizedLines
            .flatMap { line -> line.split(" ") }
            .filter { token -> token.length >= 4 }
            .filterNot(::containsBlockedWord)
            .distinct()
            .take(6)
            .forEach { token ->
                queries += "name:$token"
            }

        return queries.toList()
    }

    fun buildFallbackQueries(): List<String> {
        val queries = linkedSetOf<String>()
        val numbers = collectorHints.take(6)
        val setCodes = setCodeHints.take(5)
        val hpValues = hitPointHints.take(4)

        numbers.forEach { number ->
            queries += "number:$number"
            setCodes.forEach { setCode ->
                queries += "number:$number set.ptcgoCode:$setCode"
            }
            hpValues.forEach { hp ->
                queries += "number:$number hp:$hp"
            }
        }

        setCodes.forEach { setCode ->
            queries += "set.ptcgoCode:$setCode"
        }

        return queries.toList()
    }

    fun candidateNames(): List<String> = nameHints

    fun collectorNumbers(): List<String> = collectorHints

    fun collectorTotals(): List<Int> = collectorTotals

    fun setCodeCandidates(): List<String> = setCodeHints

    fun hitPointsCandidates(): List<Int> = hitPointHints

    fun bestNameHint(): String? = nameHints.firstOrNull()

    fun collectorNumberHint(): String? = collectorHints.firstOrNull()

    fun bestSetCodeHint(): String? = setCodeHints.firstOrNull()

    fun bestHitPointHint(): Int? = hitPointHints.firstOrNull()

    fun pickBest(candidates: List<CardDto>): CardDto? {
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull(::scoreCard)
    }

    fun matchReason(card: CardDto): String {
        val nameExact = normalizedLines.any { it == normalize(card.name) }
        val hpMatch = hasHitPointsMatch(card)
        val numberMatch = hasNumberMatch(card.number)
        val setCodeMatch = hasSetCodeMatch(card)

        return when {
            nameExact && hpMatch && numberMatch -> "Name + KP + Nummer erkannt"
            nameExact && hpMatch -> "Name + KP erkannt"
            nameExact && numberMatch && setCodeMatch -> "Name + Nummer + Set-Code erkannt"
            nameExact && numberMatch -> "Name + Nummer erkannt"
            nameExact -> "Name erkannt"
            hpMatch && numberMatch -> "KP + Nummer erkannt"
            hpMatch -> "KP erkannt"
            numberMatch && setCodeMatch -> "Nummer + Set-Code erkannt"
            numberMatch -> "Nummer erkannt"
            else -> "Bestes OCR-Fuzzy-Match"
        }
    }

    private fun scoreCard(card: CardDto): Int {
        var score = 0
        val cardName = normalize(card.name)
        val setName = normalize(card.cardSet?.name.orEmpty())
        val rarity = normalize(card.rarity.orEmpty())

        val nameMatch = normalizedLines.any { it == cardName }
        val hpMatch = hasHitPointsMatch(card)
        val numberMatch = hasNumberMatch(card.number)
        val setCodeMatch = hasSetCodeMatch(card)

        if (nameMatch) score += 64
        if (hpMatch) score += 44
        if (numberMatch) score += 26
        if (setCodeMatch) score += 24
        if (hasCollectorTotalMatch(card)) score += 12
        if (setName.isNotBlank() && normalizedFull.contains(setName)) score += 18
        if (rarity.isNotBlank() && normalizedFull.contains(rarity.take(max(4, rarity.length / 2)))) score += 8

        if (nameMatch && hpMatch) score += 24
        if (nameMatch && numberMatch) score += 14
        if (hpMatch && numberMatch) score += 10

        score += tokenOverlap(cardName, normalizedFull) * 10

        val shortName = cardName.split(" ").firstOrNull().orEmpty()
        if (shortName.length > 3 && normalizedFull.contains(shortName)) score += 5

        return score
    }

    private fun tokenOverlap(left: String, right: String): Int {
        val leftTokens = left.split(" ").filter { it.length > 2 }.toSet()
        val rightTokens = right.split(" ").filter { it.length > 2 }.toSet()
        return leftTokens.intersect(rightTokens).size
    }

    private fun extractNameHints(rawLines: List<String>): List<String> {
        return rawLines
            .asSequence()
            .map(::cleanupNameLine)
            .filter { it.length in 3..32 }
            .filter { it.any(Char::isLetter) }
            .filter { !it.contains("/") }
            .filter { it.split(" ").size <= 4 }
            .filterNot { it.contains(Regex("(?i)\\bx\\s*2\\b")) }
            .filterNot { containsBlockedWord(normalize(it)) }
            .filterNot { text ->
                val digits = text.count(Char::isDigit)
                digits > 0 && digits.toDouble() / text.length > 0.35
            }
            .distinct()
            .toList()
    }

    private fun extractHitPointHints(rawLines: List<String>): List<Int> {
        val hints = linkedSetOf<Int>()
        val hpLabelPattern = Regex("""(?i)\b(?:HP|KP|PV|PS)\s*([0-9]{2,3})\b""")
        val hpSuffixPattern = Regex("""(?i)\b([0-9]{2,3})\s*(?:HP|KP|PV|PS)\b""")

        rawLines.forEach { line ->
            hpLabelPattern.findAll(line).forEach { match ->
                val hp = match.groupValues[1].toIntOrNull()
                if (hp != null && hp in 20..400) hints += hp
            }
            hpSuffixPattern.findAll(line).forEach { match ->
                val hp = match.groupValues[1].toIntOrNull()
                if (hp != null && hp in 20..400) hints += hp
            }
        }

        return hints.take(6).toList()
    }

    private fun extractNameHpHints(rawLines: List<String>): List<NameHpHint> {
        val hints = linkedMapOf<String, NameHpHint>()
        val nameThenHpPattern = Regex(
            """(?i)\b([\p{L}][\p{L}\p{M}\-'. ]{1,30})\s*(?:HP|KP|PV|PS)\s*([0-9]{2,3})\b"""
        )
        val nameNumberHpPattern = Regex(
            """(?i)\b([\p{L}][\p{L}\p{M}\-'. ]{1,30})\s+([0-9]{2,3})\s*(?:HP|KP|PV|PS)\b"""
        )

        rawLines.forEach { line ->
            listOf(nameThenHpPattern, nameNumberHpPattern).forEach { pattern ->
                pattern.findAll(line).forEach matchLoop@{ match ->
                    val rawName = cleanupNameLine(match.groupValues[1])
                    val hp = match.groupValues[2].toIntOrNull() ?: return@matchLoop
                    val normalizedName = normalize(rawName)

                    if (rawName.isBlank() || hp !in 20..400 || containsBlockedWord(normalizedName)) {
                        return@matchLoop
                    }

                    val key = "$normalizedName#$hp"
                    hints[key] = NameHpHint(name = rawName, hp = hp)
                }
            }
        }

        return hints.values.toList()
    }

    private fun extractCollectorHints(rawLines: List<String>): List<String> {
        val slashPattern = Regex("""\b([A-Z]{0,4}\d{1,3})\s*/\s*(\d{2,3})\b""")
        val alphaNumberPattern = Regex("""\b([A-Z]{1,4}\d{1,3})\b""")
        val numericPattern = Regex("""\b(\d{1,3})\b""")
        val hints = linkedSetOf<String>()

        rawLines.forEach { line ->
            val upper = line.uppercase()
            slashPattern.findAll(upper).forEach { match ->
                val value = match.groupValues[1].trim()
                if (value.isNotBlank()) hints += value
            }
        }

        if (hints.isNotEmpty()) return hints.toList()

        rawLines.forEach { line ->
            val upper = line.uppercase()
            alphaNumberPattern.findAll(upper).forEach { match ->
                val value = match.groupValues[1].trim()
                if (value.isNotBlank()) hints += value
            }
        }

        if (hints.isEmpty()) {
            rawLines.forEach lineLoop@{ line ->
                if (line.contains(Regex("(?i)\\b(?:HP|KP|PV|PS)\\b"))) return@lineLoop
                val upper = line.uppercase()
                numericPattern.findAll(upper).forEach { match ->
                    val value = match.groupValues[1].trimStart('0').ifBlank { "0" }
                    if (value.toIntOrNull() != null && value.toInt() <= 300) hints += value
                }
            }
        }

        return hints.take(5)
    }

    private fun extractCollectorTotals(rawLines: List<String>): List<Int> {
        val slashPattern = Regex("""\b[A-Z]{0,4}\d{1,3}\s*/\s*(\d{2,3})\b""")
        val totals = linkedSetOf<Int>()

        rawLines.forEach { line ->
            val upper = line.uppercase()
            slashPattern.findAll(upper).forEach matchLoop@{ match ->
                val total = match.groupValues[1].toIntOrNull() ?: return@matchLoop
                if (total in 10..400) totals += total
            }
        }

        return totals.toList()
    }

    private fun extractSetCodeHints(rawLines: List<String>): List<String> {
        val pattern = Regex("""\b([A-Z]{2,4})\b""")
        val blocked = setOf(
            "HP",
            "KP",
            "PV",
            "PS",
            "EX",
            "GX",
            "V",
            "VMAX",
            "VSTAR",
            "TAG",
            "EN",
            "DE",
            "FR",
            "IT",
            "ES",
            "PT",
            "JP",
            "CH",
            "KO",
            "BASIS",
            "BASIC",
            "POKEMON",
            "ENERGY"
        )
        val hints = linkedSetOf<String>()

        rawLines.forEach { line ->
            val upper = line.uppercase()
            pattern.findAll(upper).forEach { match ->
                val code = match.groupValues[1].trim()
                if (code.length in 2..5 && code !in blocked) {
                    hints += code
                }
            }
        }

        return hints.take(6).toList()
    }

    private fun normalize(value: String): String {
        val ascii = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return ascii
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanupNameLine(value: String): String {
        return value
            .replace(Regex("(?i)\\b(?:HP|KP|PV|PS)\\b\\s*\\d{1,3}"), " ")
            .replace(Regex("(?i)\\b\\d{1,3}\\s*(?:HP|KP|PV|PS)\\b"), " ")
            .replace(Regex("[^\\p{L}\\p{Nd}\\s\\-']"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun sanitizeForQuery(value: String): String {
        return cleanupNameLine(value)
            .replace("\"", " ")
            .replace("'", " ")
            .trim()
    }

    private fun hasNumberMatch(cardNumber: String?): Boolean {
        if (cardNumber.isNullOrBlank()) return false
        val normalizedCard = cardNumber.uppercase().replace(Regex("[^A-Z0-9]"), "")
        return collectorHints.any { hint ->
            val normalizedHint = hint.uppercase().replace(Regex("[^A-Z0-9]"), "")
            normalizedHint.isNotBlank() &&
                (normalizedCard == normalizedHint || normalizedCard.contains(normalizedHint))
        }
    }

    private fun hasHitPointsMatch(card: CardDto): Boolean {
        if (hitPointHints.isEmpty()) return false
        val cardHp = card.hp
            ?.replace(Regex("[^0-9]"), "")
            ?.toIntOrNull()
            ?: return false
        return hitPointHints.any { it == cardHp }
    }

    private fun hasSetCodeMatch(card: CardDto): Boolean {
        if (setCodeHints.isEmpty()) return false
        val cardCode = card.cardSet?.ptcgoCode?.uppercase()?.trim().orEmpty()
        if (cardCode.isBlank()) return false
        return setCodeHints.any { hint ->
            hint.equals(cardCode, ignoreCase = true)
        }
    }

    private fun hasCollectorTotalMatch(card: CardDto): Boolean {
        if (collectorTotals.isEmpty()) return false
        val printedTotal = card.cardSet?.printedTotal ?: card.cardSet?.total ?: return false
        return collectorTotals.any { it == printedTotal }
    }

    private fun containsBlockedWord(text: String): Boolean {
        val blocked = setOf(
            "ability",
            "resistance",
            "weakness",
            "retreat",
            "schwache",
            "schwaeche",
            "resistenz",
            "ruckzug",
            "rueckzug",
            "fahigkeit",
            "faehigkeit",
            "entwickelt",
            "evolves",
            "basis",
            "basic",
            "holo",
            "shiny",
            "rarity",
            "stage"
        )
        return text.split(" ").any { it in blocked }
    }
}

