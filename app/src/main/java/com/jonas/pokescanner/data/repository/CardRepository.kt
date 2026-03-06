package io.owyr7.pokescanner.data.repository

import android.content.Context
import android.net.Uri
import io.owyr7.pokescanner.data.local.CardDao
import io.owyr7.pokescanner.data.local.CardEntity
import io.owyr7.pokescanner.data.remote.CardDto
import io.owyr7.pokescanner.data.remote.PokemonTcgApi
import io.owyr7.pokescanner.domain.analysis.CardMatcher
import io.owyr7.pokescanner.domain.analysis.CardVisualAnalyzer
import io.owyr7.pokescanner.domain.analysis.CardVisualInsight
import io.owyr7.pokescanner.domain.analysis.OcrAnalyzer
import io.owyr7.pokescanner.domain.analysis.OcrResult
import io.owyr7.pokescanner.domain.analysis.PokemonNameResolver
import io.owyr7.pokescanner.domain.analysis.PriceEstimator
import io.owyr7.pokescanner.domain.analysis.PriceInsight
import io.owyr7.pokescanner.domain.model.CardInfo
import io.owyr7.pokescanner.domain.model.ScanOutcome
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer

class CardRepository(
    private val api: PokemonTcgApi,
    private val dao: CardDao,
    private val ocrAnalyzer: OcrAnalyzer,
    private val visualAnalyzer: CardVisualAnalyzer,
    private val priceEstimator: PriceEstimator
) {
    fun observeIndex(): Flow<List<CardEntity>> = dao.observeAll()

    suspend fun removeFromIndex(localId: Long) {
        dao.deleteById(localId)
    }

    suspend fun analyzeCard(context: Context, imageUri: Uri): ScanOutcome {
        return try {
            val ocrResult = ocrAnalyzer.extractText(context, imageUri)
            if (ocrResult.lines.isEmpty()) {
                return ScanOutcome(
                    card = null,
                    recognizedText = "",
                    languageGuess = ocrResult.languageGuess,
                    errorMessage = "Kein Kartentext erkannt. Halte die Karte naeher und mit gutem Licht."
                )
            }

            val matcher = CardMatcher(ocrResult.lines)
            val translatedNames = PokemonNameResolver.resolveMany(
                context = context,
                rawNames = matcher.candidateNames()
            )
            val translatedQueries = buildTranslatedQueries(
                englishNames = translatedNames,
                hitPoints = matcher.hitPointsCandidates()
            )
            val queries = (matcher.buildQueries() + translatedQueries).distinct()

            if (queries.isEmpty()) {
                return ScanOutcome(
                    card = null,
                    recognizedText = ocrResult.fullText,
                    languageGuess = ocrResult.languageGuess,
                    errorMessage = "Kein gueltiger Name/KP erkannt. Halte Name und KP oben auf der Karte klar sichtbar."
                )
            }

            val candidates = fetchCandidates(
                primaryQueries = queries,
                fallbackQueries = matcher.buildFallbackQueries()
            )
            var bestMatch = pickReliableMatch(candidates, matcher, translatedNames)

            if (bestMatch == null) {
                val nameHpQueries = buildNameHpRecoveryQueries(matcher, translatedNames)
                val nameHpCandidates = fetchCandidates(
                    primaryQueries = nameHpQueries,
                    fallbackQueries = emptyList()
                )
                bestMatch = pickReliableMatch(nameHpCandidates, matcher, translatedNames)
            }

            if (bestMatch == null) {
                val numberQueries = buildNumberFirstQueries(matcher, ocrResult, translatedNames)
                val numberCandidates = fetchCandidates(
                    primaryQueries = numberQueries,
                    fallbackQueries = emptyList()
                )
                bestMatch = pickReliableMatch(numberCandidates, matcher, translatedNames)
            }

            if (bestMatch == null) {
                return ScanOutcome(
                    card = null,
                    recognizedText = ocrResult.fullText,
                    languageGuess = ocrResult.languageGuess,
                    errorMessage = "Keine sichere Online-Karte gefunden. Halte Name + KP oben klar sichtbar und aktiviere bei Dunkelheit den Blitz."
                )
            }

            val matchedCard = bestMatch
            val enrichedCard = runCatching { api.enrichCard(matchedCard) }
                .getOrDefault(matchedCard)

            val visualInsight = visualAnalyzer.analyze(context, imageUri)
            val insight = priceEstimator.estimate(enrichedCard, ocrResult, visualInsight)
            val cardInfo = enrichedCard.toDomain(
                ocrResult = ocrResult,
                visualInsight = visualInsight,
                insight = insight,
                matchReason = matcher.matchReason(enrichedCard)
            )
            dao.insert(cardInfo.toEntity())

            ScanOutcome(
                card = cardInfo,
                recognizedText = ocrResult.fullText,
                languageGuess = ocrResult.languageGuess,
                errorMessage = null
            )
        } catch (error: Exception) {
            ScanOutcome(
                card = null,
                recognizedText = "",
                languageGuess = "Unbekannt",
                errorMessage = "Scan fehlgeschlagen: ${error.message ?: "Unbekannter Fehler"}"
            )
        }
    }

    private fun buildTranslatedQueries(
        englishNames: List<String>,
        hitPoints: List<Int>
    ): List<String> {
        val queries = linkedSetOf<String>()
        val hpHints = hitPoints.take(5)

        englishNames.forEach { englishName ->
            val safe = englishName
                .replace("\"", "")
                .trim()
            if (safe.isBlank()) return@forEach

            hpHints.forEach { hp ->
                queries += "name:\"$safe\" hp:$hp"
            }
            queries += "name:\"$safe\""
            safe.split(" ")
                .map(String::trim)
                .filter { it.length >= 3 }
                .take(3)
                .forEach { token ->
                    queries += "name:$token"
                }
        }

        return queries.toList()
    }

    private fun buildNameHpRecoveryQueries(
        matcher: CardMatcher,
        translatedNames: List<String>
    ): List<String> {
        val queries = linkedSetOf<String>()
        val hpHints = matcher.hitPointsCandidates().take(6)
        val names = (matcher.candidateNames() + translatedNames)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)

        names.forEach { rawName ->
            val safeName = rawName.replace("\"", "").trim()
            if (safeName.isBlank()) return@forEach

            hpHints.forEach { hp ->
                queries += "name:\"$safeName\" hp:$hp"
            }

            queries += "name:\"$safeName\""
        }

        hpHints.forEach { hp ->
            queries += "hp:$hp"
        }

        return queries.toList()
    }

    private fun buildNumberFirstQueries(
        matcher: CardMatcher,
        ocrResult: OcrResult,
        translatedNames: List<String>
    ): List<String> {
        val queries = linkedSetOf<String>()
        val numbers = matcher.collectorNumbers().take(8)
        val totals = matcher.collectorTotals().take(6)
        val setCodes = matcher.setCodeCandidates().take(6)

        numbers.forEach { number ->
            queries += "number:$number"
            totals.forEach { total ->
                queries += "number:$number set.printedTotal:$total"
                queries += "number:$number set.total:$total"
            }
            setCodes.forEach { setCode ->
                queries += "number:$number set.ptcgoCode:$setCode"
            }
        }

        setCodes.forEach { setCode ->
            queries += "set.ptcgoCode:$setCode"
        }

        extractCollectorNumbersFromRawText(ocrResult.fullText).forEach { number ->
            queries += "number:$number"
        }

        translatedNames.take(4).forEach { englishName ->
            val clean = englishName.replace("\"", "").trim()
            if (clean.isNotBlank()) {
                queries += "name:\"$clean\""
                numbers.forEach { number ->
                    queries += "name:\"$clean\" number:$number"
                }
            }
        }

        return queries.toList()
    }

    private suspend fun fetchCandidates(
        primaryQueries: List<String>,
        fallbackQueries: List<String>
    ): List<CardDto> {
        val merged = linkedMapOf<String, CardDto>()
        val sanitizedPrimary = primaryQueries
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
        val sanitizedFallback = fallbackQueries
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()

        sanitizedPrimary.take(3).forEach { query ->
            runCatching { api.searchCards(query = query, pageSize = 20).data }
                .getOrElse { emptyList() }
                .forEach { card ->
                    merged[card.id] = card
                }
        }

        if (merged.isEmpty()) {
            (sanitizedPrimary.drop(3) + sanitizedFallback)
                .distinct()
                .take(3)
                .forEach { query ->
                runCatching { api.searchCards(query = query, pageSize = 24).data }
                    .getOrElse { emptyList() }
                    .forEach { card ->
                        merged[card.id] = card
                    }
            }
        }

        return merged.values.toList()
    }

    private fun pickReliableMatch(
        candidates: List<CardDto>,
        matcher: CardMatcher,
        translatedNames: List<String>
    ): CardDto? {
        if (candidates.isEmpty()) return null

        val exactTranslated = findTranslatedNameMatch(candidates, translatedNames, matcher)
        if (exactTranslated != null) return exactTranslated

        val best = matcher.pickBest(candidates) ?: return null
        val reason = matcher.matchReason(best)
        val strong = reason.contains("Name + KP") ||
            reason.contains("Name + Nummer") ||
            reason == "Name erkannt" ||
            reason.contains("KP + Nummer") ||
            reason == "KP erkannt"

        return when {
            strong -> best
            candidates.size == 1 -> best
            reason != "Bestes OCR-Fuzzy-Match" && candidates.size <= 2 -> best
            else -> null
        }
    }

    private fun findTranslatedNameMatch(
        candidates: List<CardDto>,
        translatedNames: List<String>,
        matcher: CardMatcher
    ): CardDto? {
        if (translatedNames.isEmpty()) return null
        val normalizedTargets = translatedNames.map(::normalizeName).toSet()

        val exactNameCandidates = candidates.filter { candidate ->
            normalizeName(candidate.name) in normalizedTargets
        }
        if (exactNameCandidates.isNotEmpty()) {
            return matcher.pickBest(exactNameCandidates) ?: exactNameCandidates.first()
        }

        val fuzzy = candidates.maxByOrNull { candidate ->
            val candidateName = normalizeName(candidate.name)
            normalizedTargets.maxOfOrNull { overlapScore(candidateName, it) } ?: 0
        }?.takeIf { candidate ->
            val candidateName = normalizeName(candidate.name)
            (normalizedTargets.maxOfOrNull { overlapScore(candidateName, it) } ?: 0) >= 2
        }

        return fuzzy?.let { bestFuzzy ->
            val filtered = candidates.filter { candidate ->
                normalizeName(candidate.name) == normalizeName(bestFuzzy.name)
            }
            matcher.pickBest(filtered.ifEmpty { listOf(bestFuzzy) }) ?: bestFuzzy
        }
    }

    private fun overlapScore(left: String, right: String): Int {
        val leftTokens = left.split(" ").filter { it.length >= 3 }.toSet()
        val rightTokens = right.split(" ").filter { it.length >= 3 }.toSet()
        return leftTokens.intersect(rightTokens).size
    }

    private fun normalizeName(value: String): String {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractCollectorNumbersFromRawText(text: String): List<String> {
        val slashPattern = Regex("""\b([A-Z]{0,4}\d{1,3})\s*/\s*(\d{2,3})\b""")
        val numbers = linkedSetOf<String>()

        slashPattern.findAll(text.uppercase()).forEach { match ->
            val number = match.groupValues[1].trim()
            if (number.isNotBlank()) numbers += number
        }

        return numbers.toList()
    }
}

private fun CardDto.toDomain(
    ocrResult: OcrResult,
    visualInsight: CardVisualInsight,
    insight: PriceInsight,
    matchReason: String
): CardInfo {
    val subtypesList = subtypes.orEmpty()
    val evolutionStage = deriveEvolutionStage(subtypesList)
    val specialClass = deriveSpecialClass(subtypesList, name, rarity)
    val eraBlock = mapSeriesToBlock(cardSet?.series)
    val releaseYear = parseReleaseYear(cardSet?.releaseDate)
    val rarityNormalized = rarity.orEmpty().lowercase()
    val priceVariants = tcgplayer?.prices?.keys.orEmpty().joinToString(" ").lowercase()
    val holoByRarity = rarityNormalized.contains("holo")
    val hasFoilVariant = priceVariants.contains("holo") || priceVariants.contains("reverse")
    val strongHoloVisual = visualInsight.holoScore >= 78
    val veryStrongHoloVisual = visualInsight.holoScore >= 88
    val shinyByRarity = rarityNormalized.contains("shiny") || rarityNormalized.contains("radiant")
    val strongShinyVisual = visualInsight.shinyScore >= 82

    val isHolo = holoByRarity ||
        veryStrongHoloVisual ||
        (strongHoloVisual && hasFoilVariant)
    val isShiny = shinyByRarity || strongShinyVisual

    return CardInfo(
        apiId = id,
        name = name,
        number = number,
        hitPoints = hp?.replace(Regex("[^0-9]"), "")?.toIntOrNull(),
        setName = cardSet?.name,
        series = cardSet?.series,
        eraBlock = eraBlock,
        releaseYear = releaseYear,
        rarity = rarity,
        supertype = supertype,
        subtypes = subtypesList,
        evolutionStage = evolutionStage,
        specialClass = specialClass,
        languageGuess = ocrResult.languageGuess,
        isHolo = isHolo,
        isShiny = isShiny,
        aiHoloScore = visualInsight.holoScore,
        aiShinyScore = visualInsight.shinyScore,
        visualNote = visualInsight.note,
        imageSmall = images?.small,
        imageLarge = images?.large,
        marketPriceEur = insight.marketPriceEur,
        marketPriceUsd = insight.marketPriceUsd,
        aiPriceEstimateEur = insight.aiEstimateEur,
        priceSource = insight.source,
        aiConfidence = insight.confidence,
        matchReason = matchReason,
        scanExtract = ocrResult.fullText.take(1200),
        scannedAt = System.currentTimeMillis()
    )
}

private fun CardInfo.toEntity(): CardEntity = CardEntity(
    apiId = apiId,
    name = name,
    number = number,
    hitPoints = hitPoints,
    setName = setName,
    series = series,
    eraBlock = eraBlock,
    releaseYear = releaseYear,
    rarity = rarity,
    supertype = supertype,
    subtypes = subtypes.joinToString(", "),
    evolutionStage = evolutionStage,
    specialClass = specialClass,
    languageGuess = languageGuess,
    isHolo = isHolo,
    isShiny = isShiny,
    aiHoloScore = aiHoloScore,
    aiShinyScore = aiShinyScore,
    visualNote = visualNote,
    imageUrl = imageSmall ?: imageLarge,
    marketPriceEur = marketPriceEur,
    marketPriceUsd = marketPriceUsd,
    aiPriceEstimateEur = aiPriceEstimateEur,
    priceSource = priceSource,
    aiConfidence = aiConfidence,
    matchReason = matchReason,
    scanExtract = scanExtract,
    scannedAt = scannedAt
)

private fun deriveEvolutionStage(subtypes: List<String>): String? {
    val normalized = subtypes.map { it.lowercase() }
    return when {
        normalized.any { it == "basic" || it == "basis" } -> "Basis"
        normalized.any { it.contains("stage 1") || it.contains("phase 1") } -> "Phase 1"
        normalized.any { it.contains("stage 2") || it.contains("phase 2") } -> "Phase 2"
        normalized.any { it.contains("mega") } -> "Mega"
        normalized.any { it.contains("restored") } -> "Restored"
        else -> null
    }
}

private fun deriveSpecialClass(
    subtypes: List<String>,
    name: String,
    rarity: String?
): String? {
    val source = (subtypes + listOf(name, rarity.orEmpty()))
        .joinToString(" ")
        .lowercase()

    val classes = listOf(
        "tag team",
        "vstar",
        "vmax",
        "radiant",
        "gx",
        "ex",
        "break",
        "lv.x",
        "legend",
        "prime",
        "v"
    )

    return classes.firstOrNull { token ->
        when (token) {
            "v" -> Regex("""\b(v)\b""", RegexOption.IGNORE_CASE).containsMatchIn(source)
            else -> source.contains(token)
        }
    }?.uppercase()
}

private fun mapSeriesToBlock(series: String?): String? {
    val raw = series?.trim().orEmpty()
    if (raw.isBlank()) return null

    return when {
        raw.contains("Sun & Moon", ignoreCase = true) -> "Sonne & Mond"
        raw.contains("Sword & Shield", ignoreCase = true) -> "Schwert & Schild"
        raw.contains("Scarlet & Violet", ignoreCase = true) -> "Karmesin & Purpur"
        raw.contains("Black & White", ignoreCase = true) -> "Schwarz & Weiss"
        raw.contains("Diamond & Pearl", ignoreCase = true) -> "Diamant & Perl"
        raw.contains("HeartGold", ignoreCase = true) || raw.contains("SoulSilver", ignoreCase = true) ->
            "HeartGold & SoulSilver"

        raw.contains("XY", ignoreCase = true) -> "XY"
        raw.contains("EX", ignoreCase = true) -> "EX"
        else -> raw
    }
}

private fun parseReleaseYear(releaseDate: String?): Int? {
    if (releaseDate.isNullOrBlank()) return null
    val yearToken = releaseDate.take(4)
    return yearToken.toIntOrNull()
}

