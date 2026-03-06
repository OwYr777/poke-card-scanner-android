package io.owyr7.pokescanner.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM card_index ORDER BY scannedAt DESC")
    fun observeAll(): Flow<List<CardEntity>>

    @Insert
    suspend fun insert(card: CardEntity): Long

    @Query("DELETE FROM card_index WHERE localId = :localId")
    suspend fun deleteById(localId: Long)
}


