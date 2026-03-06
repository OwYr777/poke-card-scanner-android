package io.owyr7.pokescanner.data.remote

import com.google.gson.annotations.SerializedName

data class CardSearchResponse(
    val data: List<CardDto> = emptyList()
)

data class CardDto(
    val id: String,
    val name: String,
    val number: String? = null,
    val hp: String? = null,
    val rarity: String? = null,
    val supertype: String? = null,
    val subtypes: List<String>? = null,
    @SerializedName("set")
    val cardSet: SetDto? = null,
    val images: CardImagesDto? = null,
    val tcgplayer: TcgPlayerDto? = null,
    val cardmarket: CardMarketDto? = null
)

data class SetDto(
    val id: String? = null,
    val name: String? = null,
    val series: String? = null,
    @SerializedName("ptcgoCode")
    val ptcgoCode: String? = null,
    val printedTotal: Int? = null,
    val total: Int? = null,
    val releaseDate: String? = null
)

data class CardImagesDto(
    val small: String? = null,
    val large: String? = null
)

data class TcgPlayerDto(
    val prices: Map<String, TcgPriceDto>? = null
)

data class TcgPriceDto(
    val low: Double? = null,
    val mid: Double? = null,
    val high: Double? = null,
    val market: Double? = null
)

data class CardMarketDto(
    val prices: CardMarketPricesDto? = null
)

data class CardMarketPricesDto(
    @SerializedName("averageSellPrice")
    val averageSellPrice: Double? = null,
    @SerializedName("trendPrice")
    val trendPrice: Double? = null,
    @SerializedName("reverseHoloSell")
    val reverseHoloSell: Double? = null,
    @SerializedName("lowPriceExPlus")
    val lowPriceExPlus: Double? = null
)

