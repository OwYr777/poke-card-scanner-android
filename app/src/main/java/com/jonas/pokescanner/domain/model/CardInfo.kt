package io.owyr7.pokescanner.domain.model

data class CardInfo(
    val apiId: String,
    val name: String,
    val number: String?,
    val hitPoints: Int?,
    val setName: String?,
    val series: String?,
    val eraBlock: String?,
    val releaseYear: Int?,
    val rarity: String?,
    val supertype: String?,
    val subtypes: List<String>,
    val evolutionStage: String?,
    val specialClass: String?,
    val languageGuess: String,
    val isHolo: Boolean,
    val isShiny: Boolean,
    val aiHoloScore: Int,
    val aiShinyScore: Int,
    val visualNote: String,
    val imageSmall: String?,
    val imageLarge: String?,
    val marketPriceEur: Double?,
    val marketPriceUsd: Double?,
    val aiPriceEstimateEur: Double?,
    val priceSource: String?,
    val aiConfidence: Int,
    val matchReason: String,
    val scanExtract: String,
    val scannedAt: Long
)

