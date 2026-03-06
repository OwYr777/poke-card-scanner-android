package io.owyr7.pokescanner.domain.model

data class ScanOutcome(
    val card: CardInfo?,
    val recognizedText: String,
    val languageGuess: String,
    val errorMessage: String?
)


