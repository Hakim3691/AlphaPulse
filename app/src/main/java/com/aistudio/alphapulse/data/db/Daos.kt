package dev.daemonlogic.alphapulse.data.db

/**
 * The typed queries used to read and write the database.
 *
 * Every table has its own DAO, so screens never build raw SQL by hand.
 *
 * Spec Ref: §37 Room Database, §21 Prediction Audit Ledger
 */

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PredictionDao {
    @Query("SELECT * FROM predictions ORDER BY issuedTimestamp DESC")
    fun getAllPredictionsFlow(): Flow<List<PredictionEntity>>

    @Query("SELECT * FROM predictions WHERE symbol = :symbol ORDER BY issuedTimestamp DESC")
    fun getPredictionsBySymbolFlow(symbol: String): Flow<List<PredictionEntity>>

    @Query("SELECT * FROM predictions WHERE symbol = :symbol ORDER BY issuedTimestamp DESC")
    suspend fun getPredictionsBySymbol(symbol: String): List<PredictionEntity>

    @Query("SELECT * FROM predictions ORDER BY issuedTimestamp DESC")
    suspend fun getAllPredictions(): List<PredictionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(prediction: PredictionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(predictions: List<PredictionEntity>)

    @Update
    suspend fun update(prediction: PredictionEntity)

    @Query("DELETE FROM predictions WHERE symbol = :symbol")
    suspend fun clearBySymbol(symbol: String)

    @Query("DELETE FROM predictions")
    suspend fun clearAll()
}

@Dao
interface ScreenedCoinDao {
    @Query("SELECT * FROM screened_coins ORDER BY rank ASC")
    fun getAllScreenedCoinsFlow(): Flow<List<ScreenedCoinEntity>>

    @Query("SELECT * FROM screened_coins ORDER BY rank ASC")
    suspend fun getAllScreenedCoins(): List<ScreenedCoinEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(coins: List<ScreenedCoinEntity>)

    @Query("DELETE FROM screened_coins")
    suspend fun clearAll()

    /**
     * C-37: swap the cached universe in one transaction.
     *
     * Clearing and then inserting as two statements meant a failed insert left an empty
     * cache — the dropdown, the asset selector and the selected coin's fallback price
     * all disappeared, and the next launch had nothing to show while re-screening.
     */
    @Transaction
    suspend fun replaceAll(coins: List<ScreenedCoinEntity>) {
        clearAll()
        insertAll(coins)
    }
}

/**
 * C-37: the single row that states when the cached universe was fetched and how much of
 * the venue it covered.
 */
@Dao
interface ScreenedUniverseStateDao {
    @Query("SELECT * FROM screened_universe_state WHERE id = 1")
    suspend fun get(): ScreenedUniverseStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: ScreenedUniverseStateEntity)
}

@Dao
interface TradeBufferDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrade(trade: TradeBufferEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrades(trades: List<TradeBufferEntity>)

    @Query("SELECT * FROM trade_buffer WHERE symbol = :symbol ORDER BY tradeId DESC LIMIT :limit")
    suspend fun getLatestTrades(symbol: String, limit: Int): List<TradeBufferEntity>

    @Query("DELETE FROM trade_buffer")
    suspend fun clearAll()

    @Query("DELETE FROM trade_buffer WHERE symbol = :symbol")
    suspend fun clearBySymbol(symbol: String)
}

@Dao
interface OrderBookDeltaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderBookDelta(delta: OrderBookDeltaEntity)

    @Query("SELECT * FROM order_book_deltas WHERE symbol = :symbol ORDER BY updateId DESC LIMIT :limit")
    suspend fun getLatestOrderBookDeltas(symbol: String, limit: Int): List<OrderBookDeltaEntity>

    @Query("DELETE FROM order_book_deltas")
    suspend fun clearAll()
}

@Dao
interface LiquidationHeatmapDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLiquidationHeat(lh: LiquidationHeatmapEntity)

    @Query("SELECT * FROM liquidation_heatmap WHERE symbol = :symbol ORDER BY id DESC LIMIT :limit")
    suspend fun getLatestLiquidationHeat(symbol: String, limit: Int): List<LiquidationHeatmapEntity>

    @Query("DELETE FROM liquidation_heatmap")
    suspend fun clearAll()
}

@Dao
interface VolumeProfileSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVolumeProfileSnapshot(vps: VolumeProfileSnapshotEntity)

    @Query("SELECT * FROM volume_profile_snapshots WHERE symbol = :symbol ORDER BY id DESC LIMIT :limit")
    suspend fun getLatestVolumeProfileSnapshots(symbol: String, limit: Int): List<VolumeProfileSnapshotEntity>

    @Query("DELETE FROM volume_profile_snapshots")
    suspend fun clearAll()
}

/*** New DAOs for Model Registry and Session management ***/

@Dao
interface ModelRegistryDao {
    @Query("SELECT * FROM model_registry WHERE modelId = :modelId")
    fun getModelById(modelId: String): ModelRegistryEntity?

    @Query("SELECT * FROM model_registry ORDER BY downloadTimestamp DESC")
    fun getAllModelsFlow(): Flow<List<ModelRegistryEntity>>

    @Query("SELECT * FROM model_registry ORDER BY downloadTimestamp DESC")
    suspend fun getAllModels(): List<ModelRegistryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(model: ModelRegistryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(models: List<ModelRegistryEntity>)

    @Update
    suspend fun update(model: ModelRegistryEntity)

    @Query("DELETE FROM model_registry WHERE modelId = :modelId")
    suspend fun clearByModelId(modelId: String)

    @Query("DELETE FROM model_registry")
    suspend fun clearAll()
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM session WHERE sessionId = :sessionId")
    fun getSession(sessionId: String): SessionEntity?

    @Query("SELECT * FROM session ORDER BY lastActive DESC LIMIT 1")
    fun getLatestSession(): SessionEntity?

    @Query("DELETE FROM session")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateSession(session: SessionEntity)
}

@Dao
interface DecisionRecordDao {
    @Query("SELECT * FROM decision_records ORDER BY issuedTimestamp DESC")
    suspend fun getAllDecisionRecords(): List<DecisionRecordEntity>

    /** The newest verdicts for one symbol, newest first, for the on-screen log. */
    @Query(
        "SELECT * FROM decision_records WHERE symbol = :symbol " +
            "ORDER BY issuedTimestamp DESC LIMIT :limit"
    )
    fun getDecisionHistoryFlow(symbol: String, limit: Int): Flow<List<DecisionRecordEntity>>

    /** The newest verdict for one symbol, for the coalescing check (C-29). */
    @Query(
        "SELECT * FROM decision_records WHERE symbol = :symbol " +
            "ORDER BY issuedTimestamp DESC LIMIT 1"
    )
    suspend fun latest(symbol: String): DecisionRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: DecisionRecordEntity)

    /**
     * Keep only the newest [keep] verdicts for one symbol.
     *
     * The engine evaluates every ten seconds around the clock, so an append-only
     * table would grow without bound on a device expected to run for days.
     */
    @Query(
        "DELETE FROM decision_records WHERE symbol = :symbol AND id NOT IN " +
            "(SELECT id FROM decision_records WHERE symbol = :symbol " +
            "ORDER BY issuedTimestamp DESC LIMIT :keep)"
    )
    suspend fun prune(symbol: String, keep: Int)

    @Query("DELETE FROM decision_records")
    suspend fun clearAll()
}

/**
 * The 30-day calibration weights, one row per asset and horizon (§20).
 *
 * `compositeKey` is `symbol#horizon`, so a recalibration replaces the previous
 * row for that asset instead of appending a second, contradictory one.
 */
@Dao
interface EnsembleWeightsDao {
    @Query("SELECT * FROM ensemble_weights WHERE symbol = :symbol ORDER BY horizonId ASC")
    suspend fun getForSymbol(symbol: String): List<EnsembleWeightsEntity>

    @Query("SELECT * FROM ensemble_weights WHERE symbol = :symbol ORDER BY horizonId ASC")
    fun getForSymbolFlow(symbol: String): Flow<List<EnsembleWeightsEntity>>

    @Query("SELECT * FROM ensemble_weights WHERE compositeKey = :key")
    suspend fun get(key: String): EnsembleWeightsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(weights: EnsembleWeightsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(weights: List<EnsembleWeightsEntity>)

    @Query("DELETE FROM ensemble_weights WHERE symbol = :symbol")
    suspend fun clearBySymbol(symbol: String)

    @Query("DELETE FROM ensemble_weights")
    suspend fun clearAll()
}
