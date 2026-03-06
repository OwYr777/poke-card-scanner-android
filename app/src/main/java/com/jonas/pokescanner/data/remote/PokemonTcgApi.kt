package io.owyr7.pokescanner.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.text.Normalizer

interface PokemonTcgApi {
    @GET("v2/cards")
    suspend fun searchCards(
        @Query("q") query: String,
        @Query("pageSize") pageSize: Int = 30
    ): CardSearchResponse

    suspend fun enrichCard(card: CardDto): CardDto = card
}

private interface TcgDexService {
    @GET("v2/{language}/cards")
    suspend fun searchCards(
        @Path("language") language: String,
        @Query("name") name: String? = null,
        @Query("localId") localId: String? = null
    ): List<TcgDexCardSearchDto>

    @GET("v2/{language}/cards/{id}")
    suspend fun getCard(
        @Path("language") language: String,
        @Path("id") id: String
    ): TcgDexCardDetailDto

    @GET("v2/{language}/sets/{id}")
    suspend fun getSet(
        @Path("language") language: String,
        @Path("id") id: String
    ): TcgDexSetDetailDto
}

private data class TcgDexCardSearchDto(
    val id: String,
    @SerializedName("localId")
    val localId: String? = null,
    val name: String? = null,
    val image: String? = null
)

private data class TcgDexCardDetailDto(
    val id: String,
    @SerializedName("localId")
    val localId: String? = null,
    val name: String? = null,
    val hp: Int? = null,
    val rarity: String? = null,
    val category: String? = null,
    val stage: String? = null,
    val image: String? = null,
    val set: TcgDexCardSetDto? = null,
    val pricing: TcgDexPricingDto? = null
)

private data class TcgDexCardSetDto(
    val id: String? = null,
    val name: String? = null,
    val cardCount: TcgDexCardCountDto? = null
)

private data class TcgDexCardCountDto(
    val official: Int? = null,
    val total: Int? = null
)

private data class TcgDexPricingDto(
    val cardmarket: TcgDexCardmarketDto? = null,
    val tcgplayer: JsonObject? = null
)

private data class TcgDexCardmarketDto(
    val avg: Double? = null,
    val low: Double? = null,
    val trend: Double? = null,
    @SerializedName("avg-holo")
    val avgHolo: Double? = null,
    @SerializedName("low-holo")
    val lowHolo: Double? = null
)

private data class TcgDexSetDetailDto(
    val id: String? = null,
    val name: String? = null,
    val releaseDate: String? = null,
    val serie: TcgDexSerieDto? = null,
    val tcgOnline: String? = null,
    val abbreviation: TcgDexSetAbbreviationDto? = null,
    val cardCount: TcgDexCardCountDto? = null
)

private data class TcgDexSerieDto(
    val id: String? = null,
    val name: String? = null
)

private data class TcgDexSetAbbreviationDto(
    val official: String? = null
)

private data class QueryHints(
    val nameHints: List<String>,
    val hpHints: List<Int>,
    val localIdHints: List<String>,
    val setHints: List<String>
)

private data class CandidateRef(
    val language: String,
    val id: String
)

object PokemonTcgService {
    fun create(): PokemonTcgApi {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .build()

        val service = Retrofit.Builder()
            .baseUrl("https://api.tcgdex.net/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(TcgDexService::class.java)

        return TcgDexBackedPokemonApi(service)
    }
}

private class TcgDexBackedPokemonApi(
    private val service: TcgDexService
) : PokemonTcgApi {
    private val supportedLanguages = listOf("de", "en", "fr", "es", "it", "pt", "ja", "ko")
    private val searchCache = mutableMapOf<String, CardSearchResponse>()
    private val cardCache = mutableMapOf<String, CardDto>()
    private val setCache = mutableMapOf<String, SetDto>()

    override suspend fun searchCards(query: String, pageSize: Int): CardSearchResponse {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) return CardSearchResponse()

        searchCache[trimmedQuery]?.let { cached ->
            return cached.copy(data = cached.data.take(pageSize))
        }

        val hints = parseHints(trimmedQuery)
        val refs = searchCandidateRefs(hints, maxOf(16, pageSize * 4))
        if (refs.isEmpty()) {
            val empty = CardSearchResponse()
            searchCache[trimmedQuery] = empty
            return empty
        }

        val cards = refs
            .take(maxOf(18, pageSize * 3))
            .mapNotNull { fetchCard(it.language, it.id) }

        val ranked = rankCards(cards, hints)
            .take(pageSize)

        val response = CardSearchResponse(data = ranked)
        searchCache[trimmedQuery] = response
        return response
    }

    override suspend fun enrichCard(card: CardDto): CardDto {
        val setId = card.cardSet?.id.orEmpty()
        if (setId.isBlank()) return card

        var setMeta: SetDto? = null
        for (language in supportedLanguages) {
            val fetched = fetchSet(language, setId)
            if (fetched != null) {
                setMeta = fetched
                break
            }
        }
        setMeta ?: return card

        val mergedSet = (card.cardSet ?: SetDto()).copy(
            id = card.cardSet?.id ?: setMeta.id,
            name = card.cardSet?.name ?: setMeta.name,
            series = setMeta.series ?: card.cardSet?.series,
            ptcgoCode = setMeta.ptcgoCode ?: card.cardSet?.ptcgoCode,
            printedTotal = card.cardSet?.printedTotal ?: setMeta.printedTotal,
            total = card.cardSet?.total ?: setMeta.total,
            releaseDate = setMeta.releaseDate ?: card.cardSet?.releaseDate
        )

        return card.copy(cardSet = mergedSet)
    }

    private suspend fun searchCandidateRefs(
        hints: QueryHints,
        maxCandidates: Int
    ): List<CandidateRef> {
        val refs = linkedMapOf<String, CandidateRef>()
        val names = hints.nameHints.take(4)
        val localIds = hints.localIdHints.take(3)

        fun addRefs(language: String, rows: List<TcgDexCardSearchDto>) {
            rows.forEach { row ->
                val key = "$language|${row.id}"
                refs.putIfAbsent(
                    key,
                    CandidateRef(
                        language = language,
                        id = row.id
                    )
                )
            }
        }

        names.forEach { name ->
            val cleanedName = name.trim()
            if (cleanedName.isBlank()) return@forEach

            supportedLanguages.forEach { language ->
                val rows = runCatching {
                    service.searchCards(
                        language = language,
                        name = cleanedName,
                        localId = localIds.firstOrNull()
                    )
                }.getOrElse { emptyList() }
                addRefs(language, rows)
                if (refs.size >= maxCandidates) return refs.values.toList()
            }
        }

        if (refs.isEmpty()) {
            localIds.forEach { localId ->
                val cleaned = localId.trim()
                if (cleaned.isBlank()) return@forEach

                supportedLanguages.forEach { language ->
                    val rows = runCatching {
                        service.searchCards(
                            language = language,
                            localId = cleaned
                        )
                    }.getOrElse { emptyList() }
                    addRefs(language, rows)
                    if (refs.size >= maxCandidates) return refs.values.toList()
                }
            }
        }

        return refs.values.toList()
    }

    private suspend fun fetchCard(language: String, id: String): CardDto? {
        val cacheKey = "$language|$id"
        cardCache[cacheKey]?.let { return it }

        val detail = runCatching { service.getCard(language = language, id = id) }
            .getOrNull() ?: return null

        val mapped = detail.toCardDto()
        cardCache[cacheKey] = mapped
        return mapped
    }

    private suspend fun fetchSet(language: String, id: String): SetDto? {
        val cacheKey = "$language|$id"
        setCache[cacheKey]?.let { return it }

        val detail = runCatching { service.getSet(language = language, id = id) }
            .getOrNull() ?: return null

        val mapped = SetDto(
            id = detail.id,
            name = detail.name,
            series = detail.serie?.name,
            ptcgoCode = detail.tcgOnline ?: detail.abbreviation?.official,
            printedTotal = detail.cardCount?.official,
            total = detail.cardCount?.total,
            releaseDate = detail.releaseDate
        )
        setCache[cacheKey] = mapped
        return mapped
    }

    private fun rankCards(cards: List<CardDto>, hints: QueryHints): List<CardDto> {
        if (cards.isEmpty()) return emptyList()

        val dedup = linkedMapOf<String, Pair<CardDto, Int>>()
        cards.forEach { card ->
            val score = scoreCard(card, hints)
            val existing = dedup[card.id]
            if (existing == null || score > existing.second) {
                dedup[card.id] = card to score
            }
        }

        return dedup.values
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun scoreCard(card: CardDto, hints: QueryHints): Int {
        var score = 0
        val normalizedCardName = normalize(card.name)
        val normalizedSetName = normalize(card.cardSet?.name.orEmpty())
        val normalizedSetId = normalize(card.cardSet?.id.orEmpty())
        val normalizedCardNumber = normalizeLocalId(card.number.orEmpty())
        val cardHp = card.hp?.toIntOrNull()

        hints.nameHints.forEach { hint ->
            val normalizedHint = normalize(hint)
            if (normalizedHint.isBlank()) return@forEach

            if (normalizedCardName == normalizedHint) {
                score += 72
            } else if (normalizedCardName.contains(normalizedHint)) {
                score += 42
            } else {
                score += tokenOverlap(normalizedCardName, normalizedHint) * 13
            }
        }

        if (cardHp != null && hints.hpHints.any { it == cardHp }) {
            score += 48
        }

        if (hints.localIdHints.any { hint ->
                val normalizedHint = normalizeLocalId(hint)
                normalizedHint.isNotBlank() &&
                    (normalizedCardNumber == normalizedHint || normalizedCardNumber.endsWith(normalizedHint))
            }
        ) {
            score += 34
        }

        hints.setHints.forEach { setHint ->
            val normalizedHint = normalize(setHint)
            if (normalizedHint.isBlank()) return@forEach
            if (normalizedSetId == normalizedHint || normalizedSetName.contains(normalizedHint)) {
                score += 18
            }
        }

        if (hints.nameHints.none { it.contains("&") } && card.name.contains("&")) {
            score -= 8
        }

        return score
    }

    private fun tokenOverlap(left: String, right: String): Int {
        val leftTokens = left.split(" ").filter { it.length >= 3 }.toSet()
        val rightTokens = right.split(" ").filter { it.length >= 3 }.toSet()
        return leftTokens.intersect(rightTokens).size
    }

    private fun parseHints(query: String): QueryHints {
        val nameQuotedPattern = Regex("name:\\\"([^\\\"]+)\\\"")
        val nameTokenPattern = Regex("""\bname:([^\s]+)""")
        val hpPattern = Regex("""\bhp:(\d{2,3})\b""", RegexOption.IGNORE_CASE)
        val numberPattern = Regex("""\bnumber:([^\s]+)""", RegexOption.IGNORE_CASE)
        val setCodePattern = Regex("""\bset\.(?:ptcgoCode|id):([^\s]+)""", RegexOption.IGNORE_CASE)

        val names = linkedSetOf<String>()
        val hps = linkedSetOf<Int>()
        val localIds = linkedSetOf<String>()
        val sets = linkedSetOf<String>()

        nameQuotedPattern.findAll(query).forEach { match ->
            val value = sanitizeHint(match.groupValues[1])
            if (value.isNotBlank()) names += value
        }

        nameTokenPattern.findAll(query).forEach { match ->
            val raw = match.groupValues[1]
            if (raw.startsWith("\"")) return@forEach
            val value = sanitizeHint(raw)
            if (value.length >= 3) names += value
        }

        hpPattern.findAll(query).forEach { match ->
            val value = match.groupValues[1].toIntOrNull() ?: return@forEach
            if (value in 20..400) hps += value
        }

        numberPattern.findAll(query).forEach { match ->
            val value = normalizeLocalId(match.groupValues[1])
            if (value.isNotBlank()) localIds += value
        }

        setCodePattern.findAll(query).forEach { match ->
            val value = sanitizeHint(match.groupValues[1])
            if (value.isNotBlank()) sets += value
        }

        return QueryHints(
            nameHints = names.toList(),
            hpHints = hps.toList(),
            localIdHints = localIds.toList(),
            setHints = sets.toList()
        )
    }

    private fun sanitizeHint(value: String): String {
        return value
            .replace("\"", " ")
            .replace("'", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalize(value: String): String {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeLocalId(value: String): String {
        return value
            .trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9]"), "")
    }

    private fun TcgDexCardDetailDto.toCardDto(): CardDto {
        val subtypes = buildList {
            stage?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }

            val normalizedName = name.orEmpty().uppercase()
            if ("TAG TEAM" in normalizedName) add("Tag Team")
            if ("VMAX" in normalizedName) add("VMAX")
            if ("VSTAR" in normalizedName) add("VSTAR")
            if (Regex("""\bGX\b""").containsMatchIn(normalizedName)) add("GX")
            if (Regex("""\bEX\b""").containsMatchIn(normalizedName)) add("EX")
            if (Regex("""\bV\b""").containsMatchIn(normalizedName)) add("V")
        }.distinct()

        return CardDto(
            id = id,
            name = name ?: "Unbekannt",
            number = localId,
            hp = hp?.toString(),
            rarity = rarity,
            supertype = category,
            subtypes = subtypes,
            cardSet = SetDto(
                id = set?.id,
                name = set?.name,
                printedTotal = set?.cardCount?.official,
                total = set?.cardCount?.total
            ),
            images = CardImagesDto(
                small = buildImageVariantUrl(image, high = false),
                large = buildImageVariantUrl(image, high = true)
            ),
            tcgplayer = pricing?.tcgplayer?.let(::mapTcgPlayer),
            cardmarket = pricing?.cardmarket?.toCardMarket()
        )
    }

    private fun buildImageVariantUrl(baseImageUrl: String?, high: Boolean): String? {
        val base = baseImageUrl?.trim().orEmpty()
        if (base.isBlank()) return null
        if (base.endsWith(".webp", ignoreCase = true) || base.endsWith(".jpg", ignoreCase = true)) {
            return base
        }

        val normalized = base.trimEnd('/')
        val suffix = if (high) "high.png" else "low.png"
        return "$normalized/$suffix"
    }

    private fun mapTcgPlayer(source: JsonObject): TcgPlayerDto? {
        val prices = linkedMapOf<String, TcgPriceDto>()

        source.entrySet().forEach { (rawKey, rawValue) ->
            if (rawKey == "updated" || rawKey == "unit") return@forEach
            val obj = rawValue.asJsonObjectOrNull() ?: return@forEach
            val normalizedKey = normalizePriceVariantKey(rawKey)
            prices[normalizedKey] = TcgPriceDto(
                low = obj["lowPrice"].asDoubleOrNull(),
                mid = obj["midPrice"].asDoubleOrNull(),
                high = obj["highPrice"].asDoubleOrNull(),
                market = obj["marketPrice"].asDoubleOrNull()
            )
        }

        return if (prices.isEmpty()) null else TcgPlayerDto(prices = prices)
    }

    private fun TcgDexCardmarketDto.toCardMarket(): CardMarketDto {
        return CardMarketDto(
            prices = CardMarketPricesDto(
                averageSellPrice = avg,
                trendPrice = trend,
                reverseHoloSell = avgHolo,
                lowPriceExPlus = lowHolo ?: low
            )
        )
    }

    private fun normalizePriceVariantKey(rawKey: String): String {
        val parts = rawKey
            .split("-", "_")
            .filter { it.isNotBlank() }
        if (parts.isEmpty()) return rawKey
        return buildString {
            append(parts.first())
            parts.drop(1).forEach { part ->
                append(part.replaceFirstChar(Char::uppercaseChar))
            }
        }
    }

    private fun JsonElement?.asDoubleOrNull(): Double? {
        if (this == null || isJsonNull) return null
        return runCatching { asDouble }.getOrNull()
    }

    private fun JsonElement?.asJsonObjectOrNull(): JsonObject? {
        if (this == null || isJsonNull) return null
        return runCatching { asJsonObject }.getOrNull()
    }
}

