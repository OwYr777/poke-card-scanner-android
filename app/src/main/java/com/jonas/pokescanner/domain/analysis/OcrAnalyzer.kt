package io.owyr7.pokescanner.domain.analysis

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.text.Normalizer

data class OcrResult(
    val lines: List<String>,
    val fullText: String,
    val languageGuess: String,
    val confidence: Int
)

class OcrAnalyzer {
    suspend fun extractText(context: Context, imageUri: Uri): OcrResult {
        val image = InputImage.fromFilePath(context, imageUri)
        val uniqueLines = linkedSetOf<String>()
        val latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        try {
            runRecognizer(latinRecognizer, image).forEach(uniqueLines::add)
        } finally {
            latinRecognizer.close()
        }

        if (!needsExtendedOcr(uniqueLines.toList())) {
            val mergedText = uniqueLines.joinToString("\n")
            return OcrResult(
                lines = uniqueLines.toList(),
                fullText = mergedText,
                languageGuess = detectLanguage(mergedText),
                confidence = estimateConfidence(uniqueLines.toList())
            )
        }

        val extraRecognizers = buildExtraRecognizers()
        try {
            extraRecognizers.forEach { recognizer ->
                runRecognizer(recognizer, image).forEach(uniqueLines::add)
            }
        } finally {
            extraRecognizers.forEach(TextRecognizer::close)
        }

        val mergedText = uniqueLines.joinToString("\n")
        return OcrResult(
            lines = uniqueLines.toList(),
            fullText = mergedText,
            languageGuess = detectLanguage(mergedText),
            confidence = estimateConfidence(uniqueLines.toList())
        )
    }

    private suspend fun runRecognizer(
        recognizer: TextRecognizer,
        image: InputImage
    ): List<String> {
        val result = runCatching { recognizer.process(image).await() }.getOrNull() ?: return emptyList()
        return result.textBlocks
            .flatMap { it.lines }
            .map { it.text.trim() }
            .filter { it.isNotBlank() }
    }

    private fun buildExtraRecognizers(): List<TextRecognizer> = listOf(
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()),
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()),
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()),
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    )

    private fun needsExtendedOcr(lines: List<String>): Boolean {
        if (lines.isEmpty()) return true
        if (lines.size >= 4) return false

        val full = lines.joinToString(" ")
        val hasCollector = Regex("""\b[A-Z]{0,4}\d{1,3}\s*/\s*\d{2,3}\b""")
            .containsMatchIn(full.uppercase())
        if (hasCollector) return false

        val letterCount = full.count { it.isLetter() }
        return letterCount < 28
    }

    private fun estimateConfidence(lines: List<String>): Int {
        if (lines.isEmpty()) return 0
        val avgLength = lines.sumOf { it.length }.toDouble() / lines.size
        val value = 30 + (lines.size * 4) + avgLength.toInt()
        return value.coerceIn(5, 100)
    }

    private fun detectLanguage(text: String): String {
        if (text.isBlank()) return "Unbekannt"

        var latin = 0
        var japanese = 0
        var korean = 0
        var chinese = 0
        var devanagari = 0

        text.forEach { char ->
            when {
                char in '\u3040'..'\u30FF' -> japanese++
                char in '\u4E00'..'\u9FFF' -> chinese++
                char in '\uAC00'..'\uD7AF' -> korean++
                char in '\u0900'..'\u097F' -> devanagari++
                char.isLetter() -> latin++
            }
        }

        val dominant = listOf(
            "Lateinisch" to latin,
            "Japanisch" to japanese,
            "Koreanisch" to korean,
            "Chinesisch" to chinese,
            "Devanagari" to devanagari
        ).maxByOrNull { it.second }

        val script = dominant?.takeIf { it.second > 0 }?.first ?: return "Unbekannt"
        if (script != "Lateinisch") return script

        return detectLatinLanguage(text)
    }

    private fun detectLatinLanguage(text: String): String {
        val normalized = normalizeForLanguage(text)
        val tokenSet = normalized
            .split(" ")
            .filter { it.length >= 3 }
            .toSet()

        val languageHints = listOf(
            "Deutsch" to setOf(
                "schwache",
                "resistenz",
                "ruckzug",
                "fahigkeit",
                "entwickelt",
                "basis",
                "unterstutzer",
                "trainerkarte",
                "energiekarte"
            ),
            "Englisch" to setOf(
                "weakness",
                "resistance",
                "retreat",
                "ability",
                "evolves",
                "basic",
                "supporter",
                "trainer",
                "energy"
            ),
            "Franzoesisch" to setOf(
                "faiblesse",
                "resistance",
                "retraite",
                "talent",
                "dresseur",
                "supporter",
                "energie",
                "evolue"
            ),
            "Spanisch" to setOf(
                "debilidad",
                "resistencia",
                "retirada",
                "habilidad",
                "entrenador",
                "partidario",
                "energia",
                "evoluciona"
            ),
            "Italienisch" to setOf(
                "debolezza",
                "resistenza",
                "ritirata",
                "abilita",
                "allenatore",
                "sostenitore",
                "energia",
                "evolve"
            ),
            "Portugiesisch" to setOf(
                "fraqueza",
                "resistencia",
                "recuo",
                "habilidade",
                "treinador",
                "apoiador",
                "energia",
                "evolui"
            )
        )

        val scored = languageHints.map { (language, hints) ->
            language to hints.count { it in tokenSet }
        }
        val best = scored.maxByOrNull { it.second } ?: return "Lateinisch"
        return if (best.second >= 2) best.first else "Lateinisch"
    }

    private fun normalizeForLanguage(text: String): String {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

