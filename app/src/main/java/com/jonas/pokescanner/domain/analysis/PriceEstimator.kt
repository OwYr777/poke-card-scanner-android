package io.owyr7.pokescanner.domain.analysis

import io.owyr7.pokescanner.data.remote.CardDto
import io.owyr7.pokescanner.data.remote.TcgPriceDto
import kotlin.math.roundToInt

data class PriceInsight(
    val marketPriceEur: Double?,
    val marketPriceUsd: Double?,
    val aiEstimateEur: Double?,
    val confidence: Int,
    val source: String,
    val note: String
)

class PriceEstimator {
    fun estimate(
        card: CardDto,
        ocrResult: OcrResult,
        visualInsight: CardVisualInsight
    ): PriceInsight {
        val rarity = card.rarity.orEmpty().lowercase()
        val likelyFoil = rarity.contains("holo") ||
            rarity.contains("shiny") ||
            rarity.contains("radiant") ||
            visualInsight.holoScore >= 78 ||
            visualInsight.shinyScore >= 82

        val rawMarketEur = card.cardmarket?.prices?.trendPrice
            ?: card.cardmarket?.prices?.averageSellPrice
            ?: card.cardmarket?.prices?.reverseHoloSell
            ?: card.cardmarket?.prices?.lowPriceExPlus

        val rawMarketUsd = resolveUsd(
            prices = card.tcgplayer?.prices.orEmpty(),
            preferFoil = likelyFoil
        )
        val marketEur = rawMarketEur ?: rawMarketUsd?.times(0.93)
        val marketUsd = rawMarketUsd ?: rawMarketEur?.div(0.93)
        val hasHolo = rarity.contains("holo") || visualInsight.holoScore >= 78
        val hasShiny = rarity.contains("shiny") || rarity.contains("radiant") || visualInsight.shinyScore >= 82

        val baseEur = marketEur
        val aiEstimate = baseEur?.let { eur ->
            var factor = 1.0
            if (hasHolo) factor += 0.08
            if (hasShiny) factor += 0.16
            factor += (visualInsight.holoScore / 1000.0)
            factor += (visualInsight.shinyScore / 850.0)
            if (ocrResult.languageGuess != "Lateinisch") factor += 0.03
            round2(eur * factor)
        }

        val confidence = buildConfidence(
            marketEur = marketEur,
            marketUsd = marketUsd,
            hasHolo = hasHolo,
            hasShiny = hasShiny,
            ocrConfidence = ocrResult.confidence
        )

        val source = when {
            rawMarketEur != null && rawMarketUsd != null -> "Cardmarket + TCGplayer"
            rawMarketEur != null -> "Cardmarket (+ USD konvertiert)"
            rawMarketUsd != null -> "TCGplayer (+ EUR konvertiert)"
            else -> "Kein Live-Marktfeed"
        }

        val note = when {
            aiEstimate == null -> "Keine Preisdaten in den Feeds gefunden."
            hasShiny -> "KI-Schaetzung mit Shiny-Gewichtung."
            hasHolo -> "KI-Schaetzung mit Holo-Gewichtung."
            else -> "KI-Schaetzung auf Basis der Marktdaten."
        }

        return PriceInsight(
            marketPriceEur = marketEur?.let(::round2),
            marketPriceUsd = marketUsd?.let(::round2),
            aiEstimateEur = aiEstimate,
            confidence = confidence,
            source = source,
            note = note
        )
    }

    private fun resolveUsd(
        prices: Map<String, TcgPriceDto>,
        preferFoil: Boolean
    ): Double? {
        val preferredKeys = if (preferFoil) {
            listOf("holofoil", "reverseHolofoil", "1stEditionHolofoil", "normal")
        } else {
            listOf("normal", "reverseHolofoil", "holofoil", "1stEditionHolofoil")
        }

        preferredKeys.forEach { key ->
            prices[key]?.market?.let { return it }
        }

        return prices.values.mapNotNull { it.market }.maxOrNull()
    }

    private fun buildConfidence(
        marketEur: Double?,
        marketUsd: Double?,
        hasHolo: Boolean,
        hasShiny: Boolean,
        ocrConfidence: Int
    ): Int {
        var score = 20
        if (marketEur != null) score += 25
        if (marketUsd != null) score += 20
        if (hasHolo) score += 10
        if (hasShiny) score += 10
        score += (ocrConfidence / 4)
        return score.coerceIn(5, 99)
    }

    private fun round2(value: Double): Double = (value * 100).roundToInt() / 100.0
}

