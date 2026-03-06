package io.owyr7.pokescanner.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "card_index")
data class CardEntity(
    @PrimaryKey(autoGenerate = true)
    val localId: Long = 0,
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
    val subtypes: String,
    val evolutionStage: String?,
    val specialClass: String?,
    val languageGuess: String,
    val isHolo: Boolean,
    val isShiny: Boolean,
    val aiHoloScore: Int,
    val aiShinyScore: Int,
    val visualNote: String,
    val imageUrl: String?,
    val marketPriceEur: Double?,
    val marketPriceUsd: Double?,
    val aiPriceEstimateEur: Double?,
    val priceSource: String?,
    val aiConfidence: Int,
    val matchReason: String,
    val scanExtract: String,
    val scannedAt: Long
)

