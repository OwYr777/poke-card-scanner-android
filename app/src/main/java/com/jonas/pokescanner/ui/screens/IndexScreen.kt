package io.owyr7.pokescanner.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.owyr7.pokescanner.data.local.CardEntity
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class CardSection(
    val title: String,
    val cards: List<CardEntity>
)

@Composable
fun IndexScreen(
    cards: List<CardEntity>,
    innerPadding: PaddingValues,
    onDeleteCard: (Long) -> Unit
) {
    val sections = remember(cards) { buildSections(cards) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Karten Index",
            style = MaterialTheme.typography.headlineSmall,
            color = Color(0xFFE5E7EB)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Gespeicherte Karten: ${cards.size}",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFCBD5E1)
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (cards.isEmpty()) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = "Noch keine Karten im Index. Scanne zuerst eine Karte.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                sections.forEach { section ->
                    item(key = "header_${section.title}") {
                        SectionHeader(
                            title = section.title,
                            count = section.cards.size
                        )
                    }
                    items(section.cards, key = { it.localId }) { card ->
                        IndexCardRow(
                            card = card,
                            onDelete = { onDeleteCard(card.localId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0F172A)
    ) {
        Text(
            text = "$title ($count)",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = Color(0xFFBFDBFE)
        )
    }
}

@Composable
private fun IndexCardRow(
    card: CardEntity,
    onDelete: () -> Unit
) {
    val eurFormat = remember { NumberFormat.getCurrencyInstance(Locale.GERMANY) }
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }
    val imageUrl = resolveCardPreviewUrl(
        rawUrl = card.imageUrl,
        apiId = card.apiId,
        languageGuess = card.languageGuess,
        preferHigh = false
    )

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = card.name,
                    modifier = Modifier
                        .size(80.dp, 110.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Surface(
                    modifier = Modifier
                        .size(80.dp, 110.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    color = Color(0xFF1F2937)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.ImageNotSupported,
                            contentDescription = null,
                            tint = Color(0xFF94A3B8)
                        )
                        Text(
                            text = "Online",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${card.setName ?: "Unbekannt"} - ${card.series ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = "Block: ${card.eraBlock ?: "?"} | Jahr: ${card.releaseYear ?: "-"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = "Nr: ${card.number ?: "-"} | KP: ${card.hitPoints ?: "-"} - ${card.languageGuess}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = "Typ: ${formatCardType(card.supertype, card.evolutionStage, card.specialClass)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Holo: ${yesNo(card.isHolo)} | Shiny: ${yesNo(card.isShiny)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "AI: Holo ${card.aiHoloScore}% | Shiny ${card.aiShinyScore}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = card.visualNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )

                val price = card.aiPriceEstimateEur ?: card.marketPriceEur
                Surface(
                    color = Color(0xFF0F172A),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "KI Preis: ${price?.let(eurFormat::format) ?: "-"}",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = Color(0xFFFDE68A),
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Text(
                    text = "Gescannt: ${dateFormat.format(Date(card.scannedAt))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Loeschen",
                    tint = Color(0xFFF87171)
                )
            }
        }
    }
}

private fun buildSections(cards: List<CardEntity>): List<CardSection> {
    val grouped = cards.groupBy(::categoryTitle)
    val categoryOrder = listOf("Pokemon", "Trainer", "Energie", "Andere")

    return categoryOrder.mapNotNull { title ->
        val sectionCards = grouped[title].orEmpty()
            .sortedWith(
                compareByDescending<CardEntity> { it.releaseYear ?: 0 }
                    .thenBy { normalizeForSort(it.series) }
                    .thenBy { normalizeForSort(it.setName) }
                    .thenBy { cardNumberSortKey(it.number) }
                    .thenBy { normalizeForSort(it.name) }
                    .thenByDescending { it.scannedAt }
            )
        if (sectionCards.isEmpty()) null else CardSection(title = title, cards = sectionCards)
    }
}

private fun categoryTitle(card: CardEntity): String {
    val supertype = card.supertype.orEmpty().lowercase()
    return when {
        supertype.contains("trainer") -> "Trainer"
        supertype.contains("energy") || supertype.contains("energie") -> "Energie"
        supertype.contains("pokemon") || supertype.contains("pokémon") -> "Pokemon"
        else -> "Andere"
    }
}

private fun normalizeForSort(value: String?): String {
    return value.orEmpty()
        .lowercase()
        .replace(Regex("[^\\p{L}\\p{Nd}]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun cardNumberSortKey(value: String?): Int {
    val raw = value.orEmpty()
    val number = Regex("""\d+""").find(raw)?.value?.toIntOrNull()
    return number ?: Int.MAX_VALUE
}

private fun yesNo(value: Boolean): String = if (value) "Ja" else "Nein"

private fun formatCardType(
    supertype: String?,
    evolutionStage: String?,
    specialClass: String?
): String {
    val parts = listOfNotNull(supertype?.takeIf { it.isNotBlank() }, evolutionStage, specialClass)
    return if (parts.isEmpty()) "Unbekannt" else parts.joinToString(" | ")
}

private fun resolveCardPreviewUrl(
    rawUrl: String?,
    apiId: String?,
    languageGuess: String?,
    preferHigh: Boolean
): String? {
    val cleaned = rawUrl?.trim().orEmpty()
    if (cleaned.isNotBlank()) {
        if (cleaned.endsWith(".webp", ignoreCase = true)) {
            return cleaned.replace(Regex("(?i)\\.webp$"), ".png")
        }
        if (cleaned.endsWith(".png", ignoreCase = true) ||
            cleaned.endsWith(".jpg", ignoreCase = true) ||
            cleaned.endsWith(".jpeg", ignoreCase = true) ||
            cleaned.endsWith(".webp", ignoreCase = true)
        ) {
            return cleaned
        }

        val normalized = cleaned.trimEnd('/')
        val suffix = if (preferHigh) "high.png" else "low.png"
        return "$normalized/$suffix"
    }

    val id = apiId?.trim().orEmpty()
    if (!id.contains("-")) return null

    val setId = id.substringBeforeLast("-").trim()
    val localId = id.substringAfterLast("-").trim()
    if (setId.isBlank() || localId.isBlank()) return null

    val series = setId.takeWhile { it.isLetter() }
    if (series.isBlank()) return null

    val languageCode = when (languageGuess.orEmpty().lowercase()) {
        "deutsch" -> "de"
        "englisch", "lateinisch" -> "en"
        "franzoesisch" -> "fr"
        "spanisch" -> "es"
        "italienisch" -> "it"
        "portugiesisch" -> "pt"
        "japanisch" -> "ja"
        "koreanisch" -> "ko"
        else -> "en"
    }

    val suffix = if (preferHigh) "high.png" else "low.png"
    return "https://assets.tcgdex.net/$languageCode/$series/$setId/$localId/$suffix"
}

