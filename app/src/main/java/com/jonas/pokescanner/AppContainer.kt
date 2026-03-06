package io.owyr7.pokescanner

import android.content.Context
import androidx.room.Room
import io.owyr7.pokescanner.data.local.AppDatabase
import io.owyr7.pokescanner.data.remote.PokemonTcgService
import io.owyr7.pokescanner.data.repository.CardRepository
import io.owyr7.pokescanner.domain.analysis.CardVisualAnalyzer
import io.owyr7.pokescanner.domain.analysis.OcrAnalyzer
import io.owyr7.pokescanner.domain.analysis.PriceEstimator

object AppContainer {
    @Volatile
    private var initialized = false

    lateinit var repository: CardRepository
        private set

    fun init(context: Context) {
        if (initialized) return

        synchronized(this) {
            if (initialized) return

            val database = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                "poke_card_index.db"
            )
                .fallbackToDestructiveMigration()
                .build()

            repository = CardRepository(
                api = PokemonTcgService.create(),
                dao = database.cardDao(),
                ocrAnalyzer = OcrAnalyzer(),
                visualAnalyzer = CardVisualAnalyzer(),
                priceEstimator = PriceEstimator()
            )

            initialized = true
        }
    }
}

